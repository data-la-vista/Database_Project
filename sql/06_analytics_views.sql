-- ============================================================================
-- Migration 06: Phase 2 Analytics Indexes & SQL Views
-- Run AFTER:
--   1. Rapid_Dispatch_System_creation_schema.sql
--   2. DB_Triggers_&_Procedures/Integrity_Validation_Triggers.sql
--   3. rapid_dispatch_seed-v2.sql (optional)
--   4. sql/05_fixes.sql
--
-- Adds:
--   1. Index-friendly covering indexes for analytics queries (idempotent):
--        - idx_incident_created_at         on incident (created_at)
--        - idx_assignment_incident_times   on incident_assignment (incident_id, assigned_at, arrived_at, resolved_at)
--        - idx_assignment_operator_times   on incident_assignment (operator_id, assigned_at, resolved_at)
--   2. SQL VIEWs powering the Admin live statistics panel & Phase 2 reporting:
--        - v_response_time_stats   : Min / Max / Avg response, dispatch wait, and resolution times (NULL-safe)
--        - v_incidents_per_hour    : Hourly incident volume buckets with critical/resolved counts
--        - v_operator_utilization  : Per-operator busy time vs. active observation window (division-by-zero safe)
--        - v_fleet_utilization     : Single-row fleet summary (instant & time-based utilization %)
-- ============================================================================

USE Rapid_Dispatch_System;

-- ----------------------------------------------------------------------------
-- 1. Supporting Covering Indexes (Idempotent)
-- ----------------------------------------------------------------------------
SET @idx1 := (
    SELECT COUNT(*)
      FROM information_schema.statistics
     WHERE table_schema = 'Rapid_Dispatch_System'
       AND table_name   = 'incident'
       AND index_name   = 'idx_incident_created_at'
);
SET @sql1 := IF(
    @idx1 = 0,
    'CREATE INDEX idx_incident_created_at ON Rapid_Dispatch_System.incident (created_at)',
    'SELECT ''idx_incident_created_at already exists'' AS info'
);
PREPARE s1 FROM @sql1;
EXECUTE s1;
DEALLOCATE PREPARE s1;

SET @idx2 := (
    SELECT COUNT(*)
      FROM information_schema.statistics
     WHERE table_schema = 'Rapid_Dispatch_System'
       AND table_name   = 'incident_assignment'
       AND index_name   = 'idx_assignment_incident_times'
);
SET @sql2 := IF(
    @idx2 = 0,
    'CREATE INDEX idx_assignment_incident_times ON Rapid_Dispatch_System.incident_assignment (incident_id, assigned_at, arrived_at, resolved_at)',
    'SELECT ''idx_assignment_incident_times already exists'' AS info'
);
PREPARE s2 FROM @sql2;
EXECUTE s2;
DEALLOCATE PREPARE s2;

SET @idx3 := (
    SELECT COUNT(*)
      FROM information_schema.statistics
     WHERE table_schema = 'Rapid_Dispatch_System'
       AND table_name   = 'incident_assignment'
       AND index_name   = 'idx_assignment_operator_times'
);
SET @sql3 := IF(
    @idx3 = 0,
    'CREATE INDEX idx_assignment_operator_times ON Rapid_Dispatch_System.incident_assignment (operator_id, assigned_at, resolved_at)',
    'SELECT ''idx_assignment_operator_times already exists'' AS info'
);
PREPARE s3 FROM @sql3;
EXECUTE s3;
DEALLOCATE PREPARE s3;

-- ----------------------------------------------------------------------------
-- 2. VIEW: v_response_time_stats
--    - Dispatch wait   : incident.created_at -> incident_assignment.assigned_at
--    - Response time   : incident.created_at -> incident_assignment.arrived_at
--    - Resolution time : incident.created_at -> incident_assignment.resolved_at
--    Unarrived / unresolved incidents (NULL timestamps) are excluded safely by
--    SQL aggregate NULL-skipping; GREATEST(..., 0) guards against clock skew.
-- ----------------------------------------------------------------------------
CREATE OR REPLACE VIEW v_response_time_stats AS
SELECT
    COUNT(ia.assignment_id)                                                            AS assigned_count,
    COUNT(ia.arrived_at)                                                               AS arrived_count,
    COUNT(ia.resolved_at)                                                              AS resolved_count,
    ROUND(MIN(GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.assigned_at), 0)), 2)    AS min_dispatch_wait_seconds,
    ROUND(MAX(GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.assigned_at), 0)), 2)    AS max_dispatch_wait_seconds,
    ROUND(AVG(GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.assigned_at), 0)), 2)    AS avg_dispatch_wait_seconds,
    ROUND(MIN(CASE
        WHEN ia.arrived_at IS NOT NULL
        THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.arrived_at), 0)
    END), 2)                                                                           AS min_response_time_seconds,
    ROUND(MAX(CASE
        WHEN ia.arrived_at IS NOT NULL
        THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.arrived_at), 0)
    END), 2)                                                                           AS max_response_time_seconds,
    ROUND(AVG(CASE
        WHEN ia.arrived_at IS NOT NULL
        THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.arrived_at), 0)
    END), 2)                                                                           AS avg_response_time_seconds,
    ROUND(MIN(CASE
        WHEN ia.resolved_at IS NOT NULL
        THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.resolved_at), 0)
    END), 2)                                                                           AS min_resolution_time_seconds,
    ROUND(MAX(CASE
        WHEN ia.resolved_at IS NOT NULL
        THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.resolved_at), 0)
    END), 2)                                                                           AS max_resolution_time_seconds,
    ROUND(AVG(CASE
        WHEN ia.resolved_at IS NOT NULL
        THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.resolved_at), 0)
    END), 2)                                                                           AS avg_resolution_time_seconds
FROM Rapid_Dispatch_System.incident_assignment ia
JOIN Rapid_Dispatch_System.incident i
  ON i.incident_id = ia.incident_id;

-- ----------------------------------------------------------------------------
-- 3. VIEW: v_incidents_per_hour
--    Groups incidents into clean 1-hour UTC/server buckets using created_at.
-- ----------------------------------------------------------------------------
CREATE OR REPLACE VIEW v_incidents_per_hour AS
SELECT
    DATE_FORMAT(i.created_at, '%Y-%m-%d %H:00:00')          AS hour_bucket,
    COUNT(*)                                                AS incident_count,
    SUM(CASE WHEN i.severity >= 4 THEN 1 ELSE 0 END)        AS critical_count,
    SUM(CASE WHEN i.status = 'RESOLVED' THEN 1 ELSE 0 END)  AS resolved_count,
    ROUND(AVG(i.severity), 2)                               AS avg_severity
FROM Rapid_Dispatch_System.incident i
GROUP BY DATE_FORMAT(i.created_at, '%Y-%m-%d %H:00:00')
ORDER BY hour_bucket DESC;

-- ----------------------------------------------------------------------------
-- 4. VIEW: v_operator_utilization
--    Computes each operator's cumulative busy time (assigned_at -> resolved_at
--    or NOW() if still active) divided by the system observation window since
--    the earliest recorded assignment (or operator's first assignment), safely
--    guarding against NULLs and division by zero with NULLIF(..., 0).
-- ----------------------------------------------------------------------------
CREATE OR REPLACE VIEW v_operator_utilization AS
SELECT
    o.operator_id,
    u.full_name,
    o.status,
    COUNT(ia.assignment_id)                                                             AS total_assignments,
    COUNT(ia.resolved_at)                                                               AS completed_assignments,
    SUM(CASE WHEN ia.active_operator_id IS NOT NULL THEN 1 ELSE 0 END)                  AS active_assignments,
    COALESCE(
        SUM(GREATEST(TIMESTAMPDIFF(SECOND, ia.assigned_at, COALESCE(ia.resolved_at, NOW())), 0)),
        0
    )                                                                                   AS busy_seconds,
    COALESCE(
        GREATEST(TIMESTAMPDIFF(SECOND, MIN(ia.assigned_at), NOW()), 1),
        0
    )                                                                                   AS window_seconds,
    COALESCE(
        LEAST(
            100.00,
            ROUND(
                100.0 * COALESCE(
                    SUM(GREATEST(TIMESTAMPDIFF(SECOND, ia.assigned_at, COALESCE(ia.resolved_at, NOW())), 0)),
                    0
                ) / NULLIF(GREATEST(TIMESTAMPDIFF(SECOND, MIN(ia.assigned_at), NOW()), 1), 0),
                2
            )
        ),
        0.00
    )                                                                                   AS utilization_percent
FROM Rapid_Dispatch_System.operator o
JOIN Rapid_Dispatch_System.user u
  ON u.id = o.operator_id
LEFT JOIN Rapid_Dispatch_System.incident_assignment ia
  ON ia.operator_id = o.operator_id
GROUP BY o.operator_id, u.full_name, o.status;

-- ----------------------------------------------------------------------------
-- 5. VIEW: v_fleet_utilization
--    Single-row fleet utilization snapshot:
--      - instant_utilization_percent        : BUSY / on-duty (AVAILABLE + BUSY)
--      - overall_utilization_percent        : BUSY / all registered operators
--      - avg_time_based_utilization_percent : mean time-based utilization across
--                                             operators with >= 1 assignment
--    All ratios use NULLIF(..., 0) + COALESCE(..., 0.00) to avoid div-by-zero.
-- ----------------------------------------------------------------------------
CREATE OR REPLACE VIEW v_fleet_utilization AS
SELECT
    COUNT(*)                                                                             AS total_operators,
    SUM(CASE WHEN status IN ('AVAILABLE', 'BUSY') THEN 1 ELSE 0 END)                     AS on_duty_operators,
    SUM(CASE WHEN status = 'BUSY' THEN 1 ELSE 0 END)                                     AS busy_operators,
    SUM(CASE WHEN status = 'AVAILABLE' THEN 1 ELSE 0 END)                                AS available_operators,
    SUM(CASE WHEN status = 'OFF_DUTY' THEN 1 ELSE 0 END)                                 AS off_duty_operators,
    COALESCE(
        ROUND(
            100.0 * SUM(CASE WHEN status = 'BUSY' THEN 1 ELSE 0 END)
            / NULLIF(SUM(CASE WHEN status IN ('AVAILABLE', 'BUSY') THEN 1 ELSE 0 END), 0),
            2
        ),
        0.00
    )                                                                                    AS instant_utilization_percent,
    COALESCE(
        ROUND(
            100.0 * SUM(CASE WHEN status = 'BUSY' THEN 1 ELSE 0 END)
            / NULLIF(COUNT(*), 0),
            2
        ),
        0.00
    )                                                                                    AS overall_utilization_percent,
    COALESCE(
        ROUND(
            AVG(CASE WHEN total_assignments > 0 THEN utilization_percent END),
            2
        ),
        0.00
    )                                                                                    AS avg_time_based_utilization_percent
FROM Rapid_Dispatch_System.v_operator_utilization;
