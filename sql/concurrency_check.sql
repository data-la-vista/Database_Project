-- ============================================================================
-- Rapid Dispatch System - Zero Double-Assignment & Consistency Verification
-- Every check query below (Checks 1 through 5) MUST return 0 rows.
-- ============================================================================

USE Rapid_Dispatch_System;

-- CHECK 1: Operators with more than one ACTIVE assignment (MUST return 0 rows)
SELECT operator_id, COUNT(*) AS active_count
  FROM incident_assignment
 WHERE active_operator_id IS NOT NULL
 GROUP BY operator_id
HAVING COUNT(*) > 1;

-- CHECK 2: Incidents with more than one ACTIVE assignment (MUST return 0 rows)
SELECT incident_id, COUNT(*) AS active_count
  FROM incident_assignment
 WHERE active_incident_id IS NOT NULL
 GROUP BY incident_id
HAVING COUNT(*) > 1;

-- CHECK 3: Incidents ever assigned more than once across history (MUST return 0 rows)
SELECT incident_id, COUNT(*) AS total_assignments
  FROM incident_assignment
 GROUP BY incident_id
HAVING COUNT(*) > 1;

-- CHECK 4: ASSIGNED or ARRIVED incidents with NO active assignment row (MUST return 0 rows)
SELECT i.incident_id, i.status
  FROM incident i
  LEFT JOIN incident_assignment ia
         ON ia.active_incident_id = i.incident_id
 WHERE i.status IN ('ASSIGNED', 'ARRIVED')
   AND ia.assignment_id IS NULL;

-- CHECK 5: Active assignments pointing to a non-BUSY operator or non-active incident (MUST return 0 rows)
SELECT ia.assignment_id,
       ia.operator_id,
       o.status AS operator_status,
       ia.incident_id,
       i.status AS incident_status
  FROM incident_assignment ia
  JOIN operator o ON o.operator_id = ia.operator_id
  JOIN incident i ON i.incident_id = ia.incident_id
 WHERE (ia.active_operator_id IS NOT NULL OR ia.active_incident_id IS NOT NULL)
   AND (o.status <> 'BUSY' OR i.status NOT IN ('ASSIGNED', 'ARRIVED'));

-- SUMMARY: Snapshot counts for inspection
SELECT
    (SELECT COUNT(*) FROM operator WHERE status = 'BUSY')                          AS busy_operators,
    (SELECT COUNT(*) FROM operator WHERE status = 'AVAILABLE')                     AS available_operators,
    (SELECT COUNT(*) FROM incident WHERE status = 'ASSIGNED')                      AS assigned_incidents,
    (SELECT COUNT(*) FROM incident WHERE status = 'PENDING')                       AS pending_incidents,
    (SELECT COUNT(*) FROM incident_assignment WHERE active_operator_id IS NOT NULL) AS active_assignments,
    (SELECT COUNT(*) FROM incident_assignment_log WHERE status = 'SUCCESS')        AS success_logs,
    (SELECT COUNT(*) FROM incident_assignment_log WHERE status = 'FAILED')         AS failed_logs;
