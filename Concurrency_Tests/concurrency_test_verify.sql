-- ============================================================================
-- Rapid Dispatch System - Concurrency & Zero-Double-Assignment Verification
-- Run after concurrency_test_runner.py completes.
-- ============================================================================

USE Rapid_Dispatch_System;

-- 1. ZERO DOUBLE-ASSIGNMENT PROOF (both counts MUST be 0)
SELECT
    (SELECT COUNT(*) FROM (
        SELECT incident_id FROM incident_assignment GROUP BY incident_id HAVING COUNT(*) > 1
    ) AS dup_inc) AS duplicate_incident_assignments,
    (SELECT COUNT(*) FROM (
        SELECT operator_id FROM incident_assignment WHERE active_operator_id IS NOT NULL GROUP BY operator_id HAVING COUNT(*) > 1
    ) AS dup_op) AS duplicate_active_operators;

-- 2. STATE CONSISTENCY PROOF (all four columns MUST match = 60 for default 60-op fixture)
SELECT
    (SELECT COUNT(*) FROM operator WHERE status = 'BUSY')                          AS busy_operators,
    (SELECT COUNT(*) FROM incident WHERE status = 'ASSIGNED')                      AS assigned_incidents,
    (SELECT COUNT(*) FROM incident_assignment WHERE active_operator_id IS NOT NULL) AS active_assignments,
    (SELECT COUNT(*) FROM incident_assignment_log WHERE status = 'SUCCESS')        AS success_logs;

-- 3. LEFTOVER & FAILURE LOG CHECK (expect 20 PENDING incidents, 0 AVAILABLE ops, >=20 FAILED logs)
SELECT
    (SELECT COUNT(*) FROM operator WHERE status = 'AVAILABLE') AS remaining_available_ops,
    (SELECT COUNT(*) FROM incident WHERE status = 'PENDING')   AS remaining_pending_incidents,
    (SELECT COUNT(*) FROM incident_assignment_log WHERE status = 'FAILED' AND failure_reason = 'NO_AVAILABLE_OPERATOR') AS no_operator_failure_logs,
    (SELECT COUNT(*) FROM incident_assignment_log WHERE status = 'FAILED' AND failure_reason <> 'NO_AVAILABLE_OPERATOR') AS unexpected_sql_errors;

-- 4. PRIORITY AGING CHECK (incidents 1..5 aged Sev-1 must all be ASSIGNED)
SELECT incident_id, severity, status, created_at, virtual_created_at
  FROM incident
 WHERE incident_id BETWEEN 1 AND 10
 ORDER BY virtual_created_at ASC, incident_id ASC;
