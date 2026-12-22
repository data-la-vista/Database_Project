-- ============================================================================
-- Rapid Dispatch System - Database Constraint & Trigger Enforcement Demo
--
-- Proves that the DATABASE ITSELF (not only Java code) rejects:
--   1. Assigning a second active incident to an already-assigned operator
--      (blocked by guard_on_incident_assigenment trigger AND UNIQUE(active_operator_id))
--   2. Assigning a second operator to an already-assigned incident
--      (blocked by guard_on_incident_assigenment trigger AND UNIQUE(active_incident_id))
--   3. Direct UNIQUE(active_operator_id) & UNIQUE(active_incident_id) violation even
--      if status rows were manually stale
--   4. Going OFF_DUTY while BUSY on an active assignment
--      (blocked by illegal_status_update_for_operator trigger)
--
-- Run with:
--   mysql -u root -p --force < sql/constraint_violation_demo.sql
-- (--force lets MySQL print each expected error and continue to the next test)
-- ============================================================================

USE Rapid_Dispatch_System;

-- Create isolated demo records (high IDs so we don't collide with seed data)
START TRANSACTION;

INSERT INTO user (id, role, full_name, email, password) VALUES
(900001, 'CITIZEN',  'Demo Citizen',    'demo.citizen.900001@example.com',  '$2a$10$demoplaceholderhash000000000000000000000000000000001'),
(900002, 'OPERATOR', 'Demo Operator A', 'demo.op.a.900002@example.com',     '$2a$10$demoplaceholderhash000000000000000000000000000000002'),
(900003, 'OPERATOR', 'Demo Operator B', 'demo.op.b.900003@example.com',     '$2a$10$demoplaceholderhash000000000000000000000000000000003');

INSERT INTO citizen (citizen_id, phone_number) VALUES (900001, '+201000000000');
INSERT INTO operator (operator_id, status) VALUES (900002, 'AVAILABLE'), (900003, 'AVAILABLE');
INSERT INTO operator_location (operator_id, location) VALUES
(900002, ST_PointFromText('POINT(31.200100 29.918700)', 4326)),
(900003, ST_PointFromText('POINT(31.200200 29.918800)', 4326));

INSERT INTO incident (incident_id, location, description, severity, status, citizen_id) VALUES
(900001, ST_PointFromText('POINT(31.200150 29.918750)', 4326), 'Constraint demo incident #1', 5, 'PENDING', 900001),
(900002, ST_PointFromText('POINT(31.200160 29.918760)', 4326), 'Constraint demo incident #2', 4, 'PENDING', 900001);

-- Valid first assignment: Operator 900002 -> Incident 900001
-- (Operator 900002 is still AVAILABLE before the UPDATE, so guard trigger allows it)
INSERT INTO incident_assignment (
    operator_id, incident_id, active_operator_id, active_incident_id
) VALUES (900002, 900001, 900002, 900001);

-- TEST A: Try assigning Operator 900002 to Incident 900002 BEFORE status flips to BUSY
-- Expected: ERROR 1062 (23000): Duplicate entry '900002' for key 'incident_assignment.active_operator_id'
SELECT '--- TEST A: Expect ERROR 1062 on UNIQUE(active_operator_id) ---' AS test_step;
INSERT INTO incident_assignment (
    operator_id, incident_id, active_operator_id, active_incident_id
) VALUES (900002, 900002, 900002, 900002);

-- TEST B: Try assigning Operator 900003 to Incident 900001 BEFORE status flips to ASSIGNED
-- Expected: ERROR 1062 (23000): Duplicate entry '900001' for key 'incident_assignment.active_incident_id'
SELECT '--- TEST B: Expect ERROR 1062 on UNIQUE(active_incident_id) ---' AS test_step;
INSERT INTO incident_assignment (
    operator_id, incident_id, active_operator_id, active_incident_id
) VALUES (900003, 900001, 900003, 900001);

-- Now transition statuses as normal dispatch does
UPDATE operator SET status = 'BUSY' WHERE operator_id = 900002;
UPDATE incident SET status = 'ASSIGNED' WHERE incident_id = 900001;

-- TEST C: Try marking BUSY operator OFF_DUTY while holding an active assignment
-- Expected: ERROR 1644 (45000): Condition failed: Operator trying to abandon the incident assignment
SELECT '--- TEST C: Expect ERROR 1644 from illegal_status_update_for_operator trigger ---' AS test_step;
UPDATE operator SET status = 'OFF_DUTY' WHERE operator_id = 900002;

-- TEST D: Try skipping ARRIVED and jumping directly ASSIGNED -> RESOLVED
-- Expected: ERROR 1644 (45000): UPDATE failed: status update violating lifecycle
SELECT '--- TEST D: Expect ERROR 1644 from consistent_incident_lifecycle trigger ---' AS test_step;
UPDATE incident SET status = 'RESOLVED' WHERE incident_id = 900001;

-- Clean up demo records completely
ROLLBACK;
SELECT '--- Demo transaction rolled back cleanly ---' AS done;
