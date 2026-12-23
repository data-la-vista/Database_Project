-- Admin Statistics SQL Views & Covering Indexes
USE Rapid_Dispatch_System;
-- 1. Covering indexes to keep live stats queries fast under 5,000+ incidents
SET @idx1_exists := (
    SELECT COUNT(*)
      FROM information_schema.statistics
     WHERE table_schema = 'Rapid_Dispatch_System'
       AND table_name   = 'incident'
       AND index_name   = 'idx_incident_created_status_sev'
);
SET @sql_idx1 := IF(
    @idx1_exists = 0,
    'CREATE INDEX idx_incident_created_status_sev ON Rapid_Dispatch_System.incident (created_at, status, severity)',
    'SELECT ''idx_incident_created_status_sev already exists'' AS info'
);
PREPARE stmt_idx1 FROM @sql_idx1;
EXECUTE stmt_idx1;
DEALLOCATE PREPARE stmt_idx1;

SET @idx2_exists := (
    SELECT COUNT(*)
      FROM information_schema.statistics
     WHERE table_schema = 'Rapid_Dispatch_System'
       AND table_name   = 'incident_assignment'
       AND index_name   = 'idx_assignment_metrics'
);
SET @sql_idx2 := IF(
    @idx2_exists = 0,
    'CREATE INDEX idx_assignment_metrics ON Rapid_Dispatch_System.incident_assignment (incident_id, assigned_at, arrived_at, resolved_at)',
    'SELECT ''idx_assignment_metrics already exists'' AS info'
);
PREPARE stmt_idx2 FROM @sql_idx2;
EXECUTE stmt_idx2;
DEALLOCATE PREPARE stmt_idx2;

-- 2. View: v_response_time_stats
--    Primary response time = report (incident.created_at) -> on-scene (arrived_at).
--    Also reports dispatch queue wait (created_at -> assigned_at) and resolution time.
CREATE OR REPLACE VIEW Rapid_Dispatch_System.v_response_time_stats AS
SELECT
    COUNT(ia.arrived_at) AS arrived_count,
    ROUND(AVG(
        CASE WHEN ia.arrived_at IS NOT NULL
             THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.arrived_at), 0)
        END
    ), 2) AS avg_response_time_sec,
    MIN(
        CASE WHEN ia.arrived_at IS NOT NULL
             THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.arrived_at), 0)
        END
    ) AS min_response_time_sec,
    MAX(
        CASE WHEN ia.arrived_at IS NOT NULL
             THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.arrived_at), 0)
        END
    ) AS max_response_time_sec,

    COUNT(ia.assigned_at) AS assigned_count,
    ROUND(AVG(
        GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.assigned_at), 0)
    ), 2) AS avg_dispatch_wait_sec,
    MIN(
        GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.assigned_at), 0)
    ) AS min_dispatch_wait_sec,
    MAX(
        GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.assigned_at), 0)
    ) AS max_dispatch_wait_sec,

    COUNT(ia.resolved_at) AS resolved_count,
    ROUND(AVG(
        CASE WHEN ia.resolved_at IS NOT NULL
             THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.resolved_at), 0)
        END
    ), 2) AS avg_resolution_time_sec,
    MIN(
        CASE WHEN ia.resolved_at IS NOT NULL
             THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.resolved_at), 0)
        END
    ) AS min_resolution_time_sec,
    MAX(
        CASE WHEN ia.resolved_at IS NOT NULL
             THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.resolved_at), 0)
        END
    ) AS max_resolution_time_sec
FROM Rapid_Dispatch_System.incident i
INNER JOIN Rapid_Dispatch_System.incident_assignment ia
        ON ia.incident_id = i.incident_id;

-- 3. View: v_response_time_by_severity
--    Shows avg/min/max response time per severity level (5 = Critical .. 1 = Low)
--    to verify priority ordering and starvation-free aging under load.
CREATE OR REPLACE VIEW Rapid_Dispatch_System.v_response_time_by_severity AS
SELECT
    i.severity,
    COUNT(*)             AS total_incidents,
    COUNT(ia.arrived_at) AS arrived_count,
    ROUND(AVG(
        CASE WHEN ia.arrived_at IS NOT NULL
             THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.arrived_at), 0)
        END
    ), 2) AS avg_response_time_sec,
    MIN(
        CASE WHEN ia.arrived_at IS NOT NULL
             THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.arrived_at), 0)
        END
    ) AS min_response_time_sec,
    MAX(
        CASE WHEN ia.arrived_at IS NOT NULL
             THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.arrived_at), 0)
        END
    ) AS max_response_time_sec,
    ROUND(AVG(
        CASE WHEN ia.assigned_at IS NOT NULL
             THEN GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.assigned_at), 0)
        END
    ), 2) AS avg_dispatch_wait_sec
FROM Rapid_Dispatch_System.incident i
LEFT JOIN Rapid_Dispatch_System.incident_assignment ia
       ON ia.incident_id = i.incident_id
GROUP BY i.severity
ORDER BY i.severity DESC;

-- 4. View: v_incidents_per_hour
--    Hourly incident arrival buckets with status and high-severity breakdown.
CREATE OR REPLACE VIEW Rapid_Dispatch_System.v_incidents_per_hour AS
SELECT
    DATE_FORMAT(i.created_at, '%Y-%m-%d %H:00:00') AS hour_bucket,
    COUNT(*)                                       AS total_incidents,
    SUM(CASE WHEN i.status = 'PENDING'  THEN 1 ELSE 0 END) AS pending_count,
    SUM(CASE WHEN i.status = 'ASSIGNED' THEN 1 ELSE 0 END) AS assigned_count,
    SUM(CASE WHEN i.status = 'ARRIVED'  THEN 1 ELSE 0 END) AS arrived_count,
    SUM(CASE WHEN i.status = 'RESOLVED' THEN 1 ELSE 0 END) AS resolved_count,
    SUM(CASE WHEN i.severity >= 4       THEN 1 ELSE 0 END) AS high_severity_count
FROM Rapid_Dispatch_System.incident i
GROUP BY DATE_FORMAT(i.created_at, '%Y-%m-%d %H:00:00')
ORDER BY hour_bucket DESC;

-- 5. View: v_unit_utilization
--    Real-time fleet utilization: busy units / on-duty units and busy / total.
--    Division-by-zero safe via NULLIF + COALESCE.
CREATE OR REPLACE VIEW Rapid_Dispatch_System.v_unit_utilization AS
SELECT
    COUNT(*)                                                                AS total_operators,
    COALESCE(SUM(CASE WHEN o.status = 'OFF_DUTY'  THEN 1 ELSE 0 END), 0)    AS off_duty_operators,
    COALESCE(SUM(CASE WHEN o.status = 'AVAILABLE' THEN 1 ELSE 0 END), 0)    AS available_operators,
    COALESCE(SUM(CASE WHEN o.status = 'BUSY'      THEN 1 ELSE 0 END), 0)    AS busy_operators,
    COALESCE(SUM(CASE WHEN o.status IN ('AVAILABLE', 'BUSY') THEN 1 ELSE 0 END), 0) AS on_duty_operators,
    (SELECT COUNT(*)
       FROM Rapid_Dispatch_System.incident_assignment ia
      WHERE ia.active_operator_id IS NOT NULL)                              AS active_assignments,
    COALESCE(ROUND(
        100.0 * SUM(CASE WHEN o.status = 'BUSY' THEN 1 ELSE 0 END)
              / NULLIF(SUM(CASE WHEN o.status IN ('AVAILABLE', 'BUSY') THEN 1 ELSE 0 END), 0),
        2
    ), 0.00)                                                                AS utilization_pct_on_duty,
    COALESCE(ROUND(
        100.0 * SUM(CASE WHEN o.status = 'BUSY' THEN 1 ELSE 0 END)
              / NULLIF(COUNT(*), 0),
        2
    ), 0.00)                                                                AS utilization_pct_total
FROM Rapid_Dispatch_System.operator o;