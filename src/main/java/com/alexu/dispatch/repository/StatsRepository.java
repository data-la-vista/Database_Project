package com.alexu.dispatch.repository;

import com.alexu.dispatch.dto.AdminDtos;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Raw JDBC DAO reading Phase 2 Admin Statistics directly from our handwritten SQL views
 * defined in sql/06_stats_views.sql:
 *   - v_response_time_stats
 *   - v_response_time_by_severity
 *   - v_incidents_per_hour
 *   - v_unit_utilization
 */
@Repository
public class StatsRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public StatsRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public AdminDtos.AdminStatsResponse fetchAdminStats(int hourBucketsLimit) {
        int safeLimit = Math.max(1, Math.min(hourBucketsLimit, 168));

        // 1. Incident counts by status
        Map<String, Long> incidentsByStatus = new LinkedHashMap<>();
        incidentsByStatus.put("PENDING", 0L);
        incidentsByStatus.put("ASSIGNED", 0L);
        incidentsByStatus.put("ARRIVED", 0L);
        incidentsByStatus.put("RESOLVED", 0L);

        jdbc.query("SELECT status, COUNT(*) AS cnt FROM incident GROUP BY status", rs -> {
            incidentsByStatus.put(rs.getString("status"), rs.getLong("cnt"));
        });
        long totalIncidents = incidentsByStatus.values().stream().mapToLong(Long::longValue).sum();

        // 2. Pending average wait time (seconds) & rolling last-hour incident volume
        Double pendingAvgWaitSec = jdbc.getJdbcTemplate().queryForObject(
                """
                SELECT ROUND(AVG(GREATEST(TIMESTAMPDIFF(SECOND, created_at, NOW()), 0)), 2)
                  FROM incident
                 WHERE status = 'PENDING'
                """,
                Double.class
        );

        Long incidentsLastHour = jdbc.getJdbcTemplate().queryForObject(
                """
                SELECT COUNT(*)
                  FROM incident
                 WHERE created_at >= NOW() - INTERVAL 1 HOUR
                """,
                Long.class
        );

        // 3. View: v_response_time_stats
        AdminDtos.ResponseTimeStats responseTime = jdbc.getJdbcTemplate().queryForObject(
                """
                SELECT arrived_count,
                       avg_response_time_sec,
                       min_response_time_sec,
                       max_response_time_sec,
                       assigned_count,
                       avg_dispatch_wait_sec,
                       min_dispatch_wait_sec,
                       max_dispatch_wait_sec,
                       resolved_count,
                       avg_resolution_time_sec,
                       min_resolution_time_sec,
                       max_resolution_time_sec
                  FROM v_response_time_stats
                """,
                (rs, rowNum) -> new AdminDtos.ResponseTimeStats(
                        rs.getLong("arrived_count"),
                        getNullableDouble(rs, "avg_response_time_sec"),
                        getNullableLong(rs, "min_response_time_sec"),
                        getNullableLong(rs, "max_response_time_sec"),
                        rs.getLong("assigned_count"),
                        getNullableDouble(rs, "avg_dispatch_wait_sec"),
                        getNullableLong(rs, "min_dispatch_wait_sec"),
                        getNullableLong(rs, "max_dispatch_wait_sec"),
                        rs.getLong("resolved_count"),
                        getNullableDouble(rs, "avg_resolution_time_sec"),
                        getNullableLong(rs, "min_resolution_time_sec"),
                        getNullableLong(rs, "max_resolution_time_sec")
                )
        );

        // 4. View: v_response_time_by_severity
        List<AdminDtos.SeverityResponseTimeStats> bySeverity = jdbc.getJdbcTemplate().query(
                """
                SELECT severity,
                       total_incidents,
                       arrived_count,
                       avg_response_time_sec,
                       min_response_time_sec,
                       max_response_time_sec,
                       avg_dispatch_wait_sec
                  FROM v_response_time_by_severity
                """,
                (rs, rowNum) -> new AdminDtos.SeverityResponseTimeStats(
                        rs.getInt("severity"),
                        rs.getLong("total_incidents"),
                        rs.getLong("arrived_count"),
                        getNullableDouble(rs, "avg_response_time_sec"),
                        getNullableLong(rs, "min_response_time_sec"),
                        getNullableLong(rs, "max_response_time_sec"),
                        getNullableDouble(rs, "avg_dispatch_wait_sec")
                )
        );

        // 5. View: v_incidents_per_hour
        List<AdminDtos.IncidentsPerHourPoint> incidentsPerHour = jdbc.query(
                """
                SELECT hour_bucket,
                       total_incidents,
                       pending_count,
                       assigned_count,
                       arrived_count,
                       resolved_count,
                       high_severity_count
                  FROM v_incidents_per_hour
                 LIMIT :limit
                """,
                Map.of("limit", safeLimit),
                (rs, rowNum) -> new AdminDtos.IncidentsPerHourPoint(
                        rs.getString("hour_bucket"),
                        rs.getLong("total_incidents"),
                        rs.getLong("pending_count"),
                        rs.getLong("assigned_count"),
                        rs.getLong("arrived_count"),
                        rs.getLong("resolved_count"),
                        rs.getLong("high_severity_count")
                )
        );

        // 6. View: v_unit_utilization
        AdminDtos.UnitUtilizationStats unitUtilization = jdbc.getJdbcTemplate().queryForObject(
                """
                SELECT total_operators,
                       off_duty_operators,
                       available_operators,
                       busy_operators,
                       on_duty_operators,
                       active_assignments,
                       utilization_pct_on_duty,
                       utilization_pct_total
                  FROM v_unit_utilization
                """,
                (rs, rowNum) -> new AdminDtos.UnitUtilizationStats(
                        rs.getLong("total_operators"),
                        rs.getLong("off_duty_operators"),
                        rs.getLong("available_operators"),
                        rs.getLong("busy_operators"),
                        rs.getLong("on_duty_operators"),
                        rs.getLong("active_assignments"),
                        rs.getDouble("utilization_pct_on_duty"),
                        rs.getDouble("utilization_pct_total")
                )
        );

        Map<String, Long> operatorsByStatus = new LinkedHashMap<>();
        operatorsByStatus.put("OFF_DUTY", unitUtilization != null ? unitUtilization.offDutyOperators() : 0L);
        operatorsByStatus.put("AVAILABLE", unitUtilization != null ? unitUtilization.availableOperators() : 0L);
        operatorsByStatus.put("BUSY", unitUtilization != null ? unitUtilization.busyOperators() : 0L);

        return new AdminDtos.AdminStatsResponse(
                totalIncidents,
                incidentsByStatus,
                unitUtilization != null ? unitUtilization.totalOperators() : 0L,
                operatorsByStatus,
                unitUtilization != null ? unitUtilization.activeAssignments() : 0L,
                responseTime != null ? responseTime.avgDispatchWaitSec() : null,
                pendingAvgWaitSec,
                incidentsLastHour != null ? incidentsLastHour : 0L,
                responseTime,
                bySeverity,
                incidentsPerHour,
                unitUtilization
        );
    }

    private static Long getNullableLong(ResultSet rs, String col) throws SQLException {
        long val = rs.getLong(col);
        return rs.wasNull() ? null : val;
    }

    private static Double getNullableDouble(ResultSet rs, String col) throws SQLException {
        double val = rs.getDouble(col);
        return rs.wasNull() ? null : val;
    }
}
