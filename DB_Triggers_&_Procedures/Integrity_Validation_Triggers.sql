USE Rapid_Dispatch_System;

DELIMITER $$

CREATE TRIGGER before_operator_insert
BEFORE INSERT ON Rapid_Dispatch_System.operator
FOR EACH ROW
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM user
        WHERE id = NEW.operator_id
        AND role = 'OPERATOR'
    )
    THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = "Condition failed: user does not exist or is not an OPERATOR";
    END IF;
END$$

CREATE TRIGGER before_citizen_insert
BEFORE INSERT ON Rapid_Dispatch_System.citizen
FOR EACH ROW
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM user
        WHERE id = NEW.citizen_id
        AND role = "CITIZEN"
    )
    THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = "Condition failed: user does not exist or is not an CITIZEN";
    END IF;
END$$

CREATE TRIGGER immutable_user_role
BEFORE UPDATE ON Rapid_Dispatch_System.user
FOR EACH ROW
BEGIN
    IF NEW.role <> OLD.role
    THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = "Condition failed: user cant change the Role";
    END IF;
END$$

CREATE TRIGGER illegal_status_update_for_operator
BEFORE UPDATE ON Rapid_Dispatch_System.operator
FOR EACH ROW
BEGIN
    IF 
    ((OLD.status = "BUSY" AND NEW.status IN ("AVAILABLE", "OFF_DUTY")))
    AND
    EXISTS (
        SELECT 1 FROM incident_assignment
        WHERE active_operator_id = OLD.operator_id
    )
    
    THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = "Condition failed: Operator trying to abandon the incident assignment";
    END IF;
END$$

CREATE TRIGGER consistent_incident_lifecycle
BEFORE UPDATE ON Rapid_Dispatch_System.incident
FOR EACH ROW
BEGIN
    IF
    NEW.status <> OLD.status
    AND
     NOT (
        NEW.status = "ASSIGNED" AND OLD.status = "PENDING" OR
        NEW.status = "ARRIVED" AND OLD.status = "ASSIGNED" OR
        NEW.status = "RESOLVED" AND OLD.status = "ARRIVED"
    )
    THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = "UPDATE failed: status update violating lifecycle";
    END IF;
END$$

CREATE TRIGGER guard_on_incident_assigenment
BEFORE INSERT ON Rapid_Dispatch_System.incident_assignment
FOR EACH ROW
BEGIN
    IF NOT EXISTS(
        SELECT 1 FROM operator
        WHERE operator_id = NEW.operator_id
        AND status = "AVAILABLE"
    ) OR NOT EXISTS (
        SELECT 1 FROM incident
        WHERE incident_id = NEW.incident_id
        AND status = "PENDING"
    )

    THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Assignment failed: operator not AVAILABLE or incident not PENDING';
    END IF;
END$$

CREATE TRIGGER before_incident_insert
BEFORE INSERT ON Rapid_Dispatch_System.incident
FOR EACH ROW
BEGIN
    DECLARE WEIGHTED_FACTOR INT DEFAULT 10;
    DECLARE AGING_RATE INT DEFAULT 15;
    SET NEW.virtual_created_at = DATE_SUB(
        COALESCE(NEW.created_at,NOW()),
         INTERVAL ROUND(
            ( 
            (NEW.severity * WEIGHTED_FACTOR) / AGING_RATE * 60
            )
    ) SECOND
    );
END$$

CREATE TRIGGER after_incident_arrival_update
AFTER UPDATE ON Rapid_Dispatch_System.incident
FOR EACH ROW
BEGIN
    IF (NEW.status = 'ARRIVED' AND OLD.status <> 'ARRIVED') THEN 
    UPDATE Rapid_Dispatch_System.incident_assignment
        SET arrived_at = NOW()
        WHERE active_incident_id = NEW.incident_id;
    END IF;
END$$

CREATE TRIGGER after_incident_resolved_update
AFTER UPDATE ON Rapid_Dispatch_System.incident
FOR EACH ROW
BEGIN
    DECLARE v_operator_id BIGINT DEFAULT NULL;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_operator_id = NULL;

    IF (NEW.status = 'RESOLVED' AND OLD.status <> 'RESOLVED') THEN 

        SELECT active_operator_id
        INTO v_operator_id
        FROM Rapid_Dispatch_System.incident_assignment
        WHERE active_incident_id = NEW.incident_id;

        UPDATE Rapid_Dispatch_System.incident_assignment
            SET resolved_at = NOW(),
            active_incident_id = NULL,
            active_operator_id = NULL
            WHERE active_incident_id = NEW.incident_id;

        IF v_operator_id IS NOT NULL THEN
        UPDATE Rapid_Dispatch_System.operator
            SET status= 'AVAILABLE'
            WHERE operator_id = v_operator_id;  
        END IF;
    END IF;
END$$

DELIMITER ;