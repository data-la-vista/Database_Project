package com.alexu.dispatch.repository;

import com.alexu.dispatch.config.DispatchProperties;
import com.alexu.dispatch.dto.AdminDtos;
import com.alexu.dispatch.dto.IncidentDtos;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Repository
public class IncidentRepository {

    private static final String BASE_INCIDENT_SELECT = """
            SELECT i.incident_id,
                   i.citizen_id,
                   ST_Latitude(i.location)  AS latitude,
                   ST_Longitude(i.location) AS longitude,
                   i.severity,
                   i.description,
                   i.status,
                   i.created_at,
                   i.virtual_created_at,
                   ROUND(
                       (CASE i.severity
                           WHEN 1 THEN :w1
                           WHEN 2 THEN :w2
                           WHEN 3 THEN :w3
                           WHEN 4 THEN :w4
                           WHEN 5 THEN :w5
                           ELSE i.severity * 10.0
                        END) + (GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, NOW()), 0) / 60.0) * :agingRate,
                       2
                   ) AS effective_priority,
                   ia.assignment_id,
                   ia.operator_id,
                   u.full_name              AS operator_name,
                   o.status                 AS operator_status,
                   CASE WHEN ol.location IS NOT NULL THEN ST_Latitude(ol.location)  ELSE NULL END AS operator_lat,
                   CASE WHEN ol.location IS NOT NULL THEN ST_Longitude(ol.location) ELSE NULL END AS operator_lon,
                   ia.assigned_at,
                   ia.arrived_at,
                   ia.resolved_at
              FROM incident i
              LEFT JOIN incident_assignment ia
                     ON ia.assignment_id = (
                         SELECT MAX(ia2.assignment_id)
                           FROM incident_assignment ia2
                          WHERE ia2.incident_id = i.incident_id
                     )
              LEFT JOIN operator o           ON o.operator_id = ia.operator_id
              LEFT JOIN user u               ON u.id = o.operator_id
              LEFT JOIN operator_location ol ON ol.operator_id = o.operator_id
            """;

    private static final RowMapper<IncidentDtos.IncidentResponse> INCIDENT_MAPPER = (rs, rowNum) -> {
        Long assignmentId = getNullableLong(rs, "assignment_id");
        IncidentDtos.AssignedOperatorSummary assignment = null;
        if (assignmentId != null) {
            assignment = new IncidentDtos.AssignedOperatorSummary(
                    assignmentId,
                    rs.getLong("operator_id"),
                    rs.getString("operator_name"),
                    rs.getString("operator_status"),
                    getNullableDouble(rs, "operator_lat"),
                    getNullableDouble(rs, "operator_lon"),
                    toLocalDateTime(rs.getTimestamp("assigned_at")),
                    toLocalDateTime(rs.getTimestamp("arrived_at")),
                    toLocalDateTime(rs.getTimestamp("resolved_at"))
            );
        }

        return new IncidentDtos.IncidentResponse(
                rs.getLong("incident_id"),
                rs.getLong("citizen_id"),
                rs.getDouble("latitude"),
                rs.getDouble("longitude"),
                rs.getInt("severity"),
                rs.getString("description"),
                rs.getString("status"),
                toLocalDateTime(rs.getTimestamp("created_at")),
                toLocalDateTime(rs.getTimestamp("virtual_created_at")),
                rs.getDouble("effective_priority"),
                assignment
        );
    };

    private final NamedParameterJdbcTemplate jdbc;

    public IncidentRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long insertIncident(long citizenId, double latitude, double longitude, int severity, String description) {
        String sql = """
                INSERT INTO incident (location, description, severity, status, citizen_id)
                VALUES (ST_PointFromText(:wkt, 4326), :description, :severity, 'PENDING', :citizenId)
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("wkt", toWktPoint(latitude, longitude))
                .addValue("description", description)
                .addValue("severity", severity)
                .addValue("citizenId", citizenId);

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(sql, params, keyHolder, new String[]{"incident_id"});
        return Objects.requireNonNull(keyHolder.getKey(), "Failed to retrieve generated incident_id").longValue();
    }

    public Optional<IncidentDtos.IncidentResponse> findById(long incidentId, DispatchProperties.Priority priority) {
        String sql = BASE_INCIDENT_SELECT + " WHERE i.incident_id = :incidentId";
        MapSqlParameterSource params = priorityParams(priority).addValue("incidentId", incidentId);
        return jdbc.query(sql, params, INCIDENT_MAPPER).stream().findFirst();
    }

    public List<IncidentDtos.IncidentResponse> findByCitizenId(long citizenId, DispatchProperties.Priority priority) {
        String sql = BASE_INCIDENT_SELECT + " WHERE i.citizen_id = :citizenId ORDER BY i.created_at DESC, i.incident_id DESC";
        MapSqlParameterSource params = priorityParams(priority).addValue("citizenId", citizenId);
        return jdbc.query(sql, params, INCIDENT_MAPPER);
    }

    public List<IncidentDtos.IncidentResponse> findAllForAdmin(DispatchProperties.Priority priority) {
        String sql = BASE_INCIDENT_SELECT + " ORDER BY FIELD(i.status, 'PENDING', 'ASSIGNED', 'ARRIVED', 'RESOLVED'), i.virtual_created_at ASC, i.incident_id ASC";
        return jdbc.query(sql, priorityParams(priority), INCIDENT_MAPPER);
    }

    public int updateStatus(long incidentId, String newStatus) {
        String sql = "UPDATE incident SET status = :status WHERE incident_id = :incidentId";
        return jdbc.update(sql, Map.of("status", newStatus, "incidentId", incidentId));
    }

    public AdminDtos.AdminStatsResponse getAdminStats() {
        Map<String, Long> incidentsByStatus = new LinkedHashMap<>();
        incidentsByStatus.put("PENDING", 0L);
        incidentsByStatus.put("ASSIGNED", 0L);
        incidentsByStatus.put("ARRIVED", 0L);
        incidentsByStatus.put("RESOLVED", 0L);

        jdbc.query("SELECT status, COUNT(*) AS cnt FROM incident GROUP BY status", rs -> {
            incidentsByStatus.put(rs.getString("status"), rs.getLong("cnt"));
        });
        long totalIncidents = incidentsByStatus.values().stream().mapToLong(Long::longValue).sum();

        Map<String, Long> operatorsByStatus = new LinkedHashMap<>();
        operatorsByStatus.put("OFF_DUTY", 0L);
        operatorsByStatus.put("AVAILABLE", 0L);
        operatorsByStatus.put("BUSY", 0L);

        jdbc.query("SELECT status, COUNT(*) AS cnt FROM operator GROUP BY status", rs -> {
            operatorsByStatus.put(rs.getString("status"), rs.getLong("cnt"));
        });
        long totalOperators = operatorsByStatus.values().stream().mapToLong(Long::longValue).sum();

        Long activeAssignments = jdbc.getJdbcTemplate().queryForObject(
                "SELECT COUNT(*) FROM incident_assignment WHERE active_operator_id IS NOT NULL",
                Long.class
        );

        Double avgWaitSeconds = jdbc.getJdbcTemplate().queryForObject(
                """
                SELECT ROUND(AVG(GREATEST(TIMESTAMPDIFF(SECOND, i.created_at, ia.assigned_at), 0)), 2)
                  FROM incident i
                  JOIN incident_assignment ia ON ia.incident_id = i.incident_id
                """,
                Double.class
        );

        Double pendingAvgWaitSeconds = jdbc.getJdbcTemplate().queryForObject(
                """
                SELECT ROUND(AVG(GREATEST(TIMESTAMPDIFF(SECOND, created_at, NOW()), 0)), 2)
                  FROM incident
                 WHERE status = 'PENDING'
                """,
                Double.class
        );

        return new AdminDtos.AdminStatsResponse(
                totalIncidents,
                incidentsByStatus,
                totalOperators,
                operatorsByStatus,
                activeAssignments != null ? activeAssignments : 0L,
                avgWaitSeconds,
                pendingAvgWaitSeconds
        );
    }

    public static MapSqlParameterSource priorityParams(DispatchProperties.Priority priority) {
        return new MapSqlParameterSource()
                .addValue("w1", priority.weightFor(1))
                .addValue("w2", priority.weightFor(2))
                .addValue("w3", priority.weightFor(3))
                .addValue("w4", priority.weightFor(4))
                .addValue("w5", priority.weightFor(5))
                .addValue("agingRate", priority.getAgingRatePerMinute());
    }

    public static String toWktPoint(double latitude, double longitude) {
        if (!Double.isFinite(latitude) || !Double.isFinite(longitude)) {
            throw new IllegalArgumentException("Latitude and longitude must be finite numbers");
        }
        // MySQL 8 SRID 4326 (WGS 84) axis order is POINT(latitude longitude)
        return String.format(Locale.US, "POINT(%.6f %.6f)", latitude, longitude);
    }

    private static Long getNullableLong(ResultSet rs, String col) throws SQLException {
        long val = rs.getLong(col);
        return rs.wasNull() ? null : val;
    }

    private static Double getNullableDouble(ResultSet rs, String col) throws SQLException {
        double val = rs.getDouble(col);
        return rs.wasNull() ? null : val;
    }

    private static LocalDateTime toLocalDateTime(Timestamp ts) {
        return ts == null ? null : ts.toLocalDateTime();
    }
}
