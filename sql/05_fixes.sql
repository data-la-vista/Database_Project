-- ============================================================================
-- Migration 05: Backend Integration Fixes & Enhancements
-- Run AFTER:
--   1. Rapid_Dispatch_System_creation_schema.sql
--   2. DB_Triggers_&_Procedures/Integrity_Validation_Triggers.sql
--   3. DB_Triggers_&_Procedures/Dispatch_Next_Incident_Procedure.sql
--   4. rapid_dispatch_seed-v2.sql (optional; safe to run before or after seed)
--
-- Changes (existing SQL files are NOT modified):
--   1. Recreate sp_dispatch_next_incident() so it:
--        - Keeps Option A (index-backed virtual_created_at priority ordering:
--          effective_priority = 10*severity + 15*minutes_waiting, aligned with
--          dispatch-config.yml and before_incident_insert trigger).
--        - Breaks priority ties by oldest created_at ASC, then incident_id ASC.
--        - Adds defense-in-depth NOT EXISTS check on active_operator_id.
--        - Captures assignment_id via LAST_INSERT_ID() BEFORE inserting into
--          incident_assignment_log.
--        - Returns a single result row (assignment_id, incident_id, operator_id,
--          dispatch_status) so JDBC can inspect the match, stop batch loops,
--          and fire AssignmentListener hooks (for Phase 2 WebSockets).
--   2. Add composite index idx_incident_citizen_created on incident(citizen_id, created_at DESC)
--      for fast GET /api/incidents/mine queries without filesort.
--   3. Set a known verified BCrypt password hash (plaintext: Admin@1234) on seeded
--      ADMIN accounts (id 1..20) and sample dev accounts (operator id=21, citizen id=1021)
--      so Postman/Swagger login works immediately against seed data.
-- ============================================================================

USE Rapid_Dispatch_System;

-- ----------------------------------------------------------------------------
-- 1. Update sp_dispatch_next_incident() to return match details & tie-break
-- ----------------------------------------------------------------------------
DELIMITER $$

DROP PROCEDURE IF EXISTS sp_dispatch_next_incident$$

CREATE PROCEDURE sp_dispatch_next_incident()
proc_body: BEGIN
    DECLARE v_assignment_id BIGINT DEFAULT NULL;
    DECLARE v_incident_id BIGINT DEFAULT NULL;
    DECLARE v_operator_id BIGINT DEFAULT NULL;
    DECLARE v_cand_id BIGINT DEFAULT NULL;
    DECLARE v_done TINYINT DEFAULT 0;
    DECLARE v_incident_location POINT DEFAULT NULL;
    DECLARE v_err_msg VARCHAR(255) DEFAULT NULL;

    -- Non-locking candidate scan sorted by spherical distance from incident.
    -- Individual candidates are locked one-by-one with FOR UPDATE SKIP LOCKED below.
    DECLARE cur_ops CURSOR FOR
        SELECT o.operator_id
        FROM Rapid_Dispatch_System.operator o
        INNER JOIN Rapid_Dispatch_System.operator_location ol
            ON o.operator_id = ol.operator_id
        WHERE o.status = 'AVAILABLE'
          AND NOT EXISTS (
              SELECT 1
              FROM Rapid_Dispatch_System.incident_assignment ia
              WHERE ia.active_operator_id = o.operator_id
          )
        ORDER BY ST_Distance_Sphere(v_incident_location, ol.location) ASC,
                 o.operator_id ASC;

    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_done = 1;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        GET DIAGNOSTICS CONDITION 1 v_err_msg = MESSAGE_TEXT;
        ROLLBACK;

        INSERT INTO Rapid_Dispatch_System.incident_assignment_log (
            operator_id,
            incident_id,
            status,
            failure_reason
        )
        VALUES (v_operator_id, v_incident_id, 'FAILED', LEFT(v_err_msg, 100));

        RESIGNAL;
    END;

    -- READ COMMITTED avoids InnoDB gap locking on secondary index scans and
    -- ensures each statement sees freshly committed assignments from concurrent workers.
    SET TRANSACTION ISOLATION LEVEL READ COMMITTED;
    START TRANSACTION;

    -- 1) Lock highest effective-priority PENDING incident (lowest virtual_created_at),
    --    breaking ties by oldest created_at then incident_id.
    SELECT incident_id, location
      INTO v_incident_id, v_incident_location
      FROM Rapid_Dispatch_System.incident
     WHERE status = 'PENDING'
     ORDER BY virtual_created_at ASC, created_at ASC, incident_id ASC
     LIMIT 1
       FOR UPDATE SKIP LOCKED;

    IF v_incident_id IS NULL THEN
        ROLLBACK;
        SELECT NULL AS assignment_id,
               NULL AS incident_id,
               NULL AS operator_id,
               'NO_PENDING_INCIDENT' AS dispatch_status;
        LEAVE proc_body;
    END IF;

    -- 2) Lock nearest AVAILABLE operator using FOR UPDATE SKIP LOCKED
    OPEN cur_ops;
    op_loop: LOOP
        SET v_done = 0;
        FETCH cur_ops INTO v_cand_id;
        IF v_done = 1 THEN
            LEAVE op_loop;
        END IF;

        SET v_operator_id = NULL;

        SELECT operator_id
          INTO v_operator_id
          FROM Rapid_Dispatch_System.operator
         WHERE operator_id = v_cand_id
           AND status = 'AVAILABLE'
           FOR UPDATE SKIP LOCKED;

        IF v_operator_id IS NOT NULL THEN
            LEAVE op_loop;
        END IF;
    END LOOP op_loop;
    CLOSE cur_ops;

    IF v_operator_id IS NULL THEN
        ROLLBACK;

        INSERT INTO Rapid_Dispatch_System.incident_assignment_log (
            operator_id,
            incident_id,
            status,
            failure_reason
        )
        VALUES (NULL, v_incident_id, 'FAILED', 'NO_AVAILABLE_OPERATOR');

        SELECT NULL AS assignment_id,
               v_incident_id AS incident_id,
               NULL AS operator_id,
               'NO_AVAILABLE_OPERATOR' AS dispatch_status;
        LEAVE proc_body;
    END IF;

    -- 3) Insert active assignment (enforced by UNIQUE active_operator_id & active_incident_id)
    INSERT INTO Rapid_Dispatch_System.incident_assignment (
        operator_id,
        incident_id,
        assigned_at,
        arrived_at,
        resolved_at,
        active_operator_id,
        active_incident_id
    )
    VALUES (
        v_operator_id,
        v_incident_id,
        NOW(),
        NULL,
        NULL,
        v_operator_id,
        v_incident_id
    );

    -- Capture assignment_id BEFORE inserting into incident_assignment_log
    SET v_assignment_id = LAST_INSERT_ID();

    -- 4) Transition operator -> BUSY and incident -> ASSIGNED
    UPDATE Rapid_Dispatch_System.operator
       SET status = 'BUSY'
     WHERE operator_id = v_operator_id;

    UPDATE Rapid_Dispatch_System.incident
       SET status = 'ASSIGNED'
     WHERE incident_id = v_incident_id;

    -- 5) Record success audit log
    INSERT INTO Rapid_Dispatch_System.incident_assignment_log (
        operator_id,
        incident_id,
        status,
        failure_reason
    )
    VALUES (v_operator_id, v_incident_id, 'SUCCESS', NULL);

    COMMIT;

    SELECT v_assignment_id AS assignment_id,
           v_incident_id   AS incident_id,
           v_operator_id   AS operator_id,
           'ASSIGNED'      AS dispatch_status;
END proc_body$$

DELIMITER ;

-- ----------------------------------------------------------------------------
-- 2. Add composite index for citizen incident history (GET /api/incidents/mine)
-- ----------------------------------------------------------------------------
SET @idx_exists := (
    SELECT COUNT(*)
      FROM information_schema.statistics
     WHERE table_schema = 'Rapid_Dispatch_System'
       AND table_name   = 'incident'
       AND index_name   = 'idx_incident_citizen_created'
);
SET @sql_idx := IF(
    @idx_exists = 0,
    'CREATE INDEX idx_incident_citizen_created ON Rapid_Dispatch_System.incident (citizen_id, created_at DESC)',
    'SELECT ''idx_incident_citizen_created already exists'' AS info'
);
PREPARE stmt_idx FROM @sql_idx;
EXECUTE stmt_idx;
DEALLOCATE PREPARE stmt_idx;

-- ----------------------------------------------------------------------------
-- 3. Known verified BCrypt hash for seeded admin/sample accounts
--    Plaintext password for these dev/seeded accounts: Admin@1234
--    (Verified against Spring Security BCryptPasswordEncoder)
-- ----------------------------------------------------------------------------
UPDATE Rapid_Dispatch_System.user
   SET password = '$2a$10$tNnQQc5C4rDu/9/.WDKP8ubTsxwWb7IU9Qn3R05R/Y8L8rFuRAROG'
 WHERE (role = 'ADMIN' AND id BETWEEN 1 AND 20)
    OR id IN (21, 1021);
