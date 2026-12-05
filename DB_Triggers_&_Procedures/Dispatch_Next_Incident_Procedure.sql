USE Rapid_Dispatch_System;

DELIMITER $$

DROP PROCEDURE IF EXISTS sp_dispatch_next_incident$$

CREATE PROCEDURE sp_dispatch_next_incident()
proc_body: BEGIN
    DECLARE v_incident_id BIGINT DEFAULT NULL;
    DECLARE v_operator_id BIGINT DEFAULT NULL;
    DECLARE v_cand_id BIGINT DEFAULT NULL; --
    DECLARE v_done TINYINT DEFAULT 0; --
    DECLARE v_incident_location POINT DEFAULT NULL;
    DECLARE v_err_msg VARCHAR(255) DEFAULT NULL;

    ---- so the cursor part is like a ready for loop that prevents locking the tables when sorting by ST_Distance
    ---- I can tell it tries to make more assignments as when a operator is found locked is skipped
    ---- but he isnt assigned he is just locked by the sorting of table

    DECLARE cur_ops CURSOR FOR
        SELECT operator.operator_id
        FROM `Rapid_Dispatch_System`.operator
        JOIN operator_location on operator.operator_id = operator_location.operator_id
        WHERE operator.status = 'AVAILABLE'
        ORDER BY ST_Distance_Sphere(v_incident_location, operator_location.location) ASC,
                  operator.operator_id ASC;

    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_done = 1; -- Fired when select returns 0 rows
    -- without handler it emits warning and can abort depending on context
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
    GET DIAGNOSTICS CONDITION 1 v_err_msg = MESSAGE_TEXT; -- reads the error produced by exit handler
    -- before ROLLBACK as ROLLBACK overwrites the diagnostic area
    ROLLBACK;

    INSERT INTO Rapid_Dispatch_System.incident_assignment_log(
            operator_id ,
    incident_id ,
    status ,
    failure_reason
    )
    VALUES (v_operator_id,v_incident_id,'FAILED',LEFT(v_err_msg,100));
    RESIGNAL; -- rethrow the error to the backend instead of swallowing it
    END;


    SET TRANSACTION ISOLATION LEVEL READ COMMITTED;
    START TRANSACTION;    
    -- ==================================
    --      GET THE TOP INCIDENT
    -- ==================================
    SELECT incident_id ,location 
        INTO v_incident_id,v_incident_location
        FROM Rapid_Dispatch_System.incident
        WHERE status = 'PENDING'
        ORDER BY virtual_created_at ASC, incident_id ASC LIMIT 1
    FOR UPDATE SKIP LOCKED;

    IF v_incident_id IS NULL 
    THEN
        ROLLBACK;
        LEAVE proc_body;
    END IF;    

    -- ==================================
    --      GET THE DISPATCHED OPERATOR
    -- ==================================
    
    --- here we try to make the non locking sort and see if one is available and using it to capture a available operator to dispatch him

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
        AND  operator.status = 'AVAILABLE'
        FOR UPDATE SKIP LOCKED;

        IF v_operator_id IS NOT NULL THEN
            LEAVE op_loop;
        END IF;
    END LOOP op_loop;
    CLOSE cur_ops;

    IF v_operator_id IS NULL 
    THEN
        ROLLBACK;

        INSERT INTO Rapid_Dispatch_System.incident_assignment_log(
            operator_id ,
    incident_id ,
    status ,
    failure_reason
    )
    VALUES (NULL,v_incident_id,'FAILED','NO_AVAILABLE_OPERATOR'); 
    -- logs when an incident couldnt be dispatched because of no operators
    -- placed after ROLLBACK because if placed before ROLLBACK its rolled back
        LEAVE proc_body;
    END IF;  

    -- ==================================
    --   INSERT THE INCIDENT ASSIGNMENT
    -- ==================================

    INSERT INTO Rapid_Dispatch_System.incident_assignment(
        operator_id ,
        incident_id ,
        assigned_at ,
        arrived_at ,
        resolved_at ,
        active_operator_id,
        active_incident_id
    )
    VALUES(
        v_operator_id,
        v_incident_id,
        NOW(),
        NULL,
        NULL,
        v_operator_id,
        v_incident_id
    );

    -- ==================================
    --   UPDATE THE OPERATOR STATUS
    -- ==================================

    UPDATE Rapid_Dispatch_System.operator
    SET status = 'BUSY'
    WHERE operator_id = v_operator_id;
    
    -- FOR UPDATE SKIP LOCKED;

    -- ==================================
    --   UPDATE THE incident STATUS
    -- ==================================
    
    UPDATE Rapid_Dispatch_System.incident
    SET status = 'ASSIGNED'
    WHERE incident_id = v_incident_id;



     INSERT INTO Rapid_Dispatch_System.incident_assignment_log(
            operator_id ,
    incident_id ,
    status ,
    failure_reason
    )
    VALUES (v_operator_id,v_incident_id,'SUCCESS',NULL);


    COMMIT;
    END proc_body$$

DELIMITER ;