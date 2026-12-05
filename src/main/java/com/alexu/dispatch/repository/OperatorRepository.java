package com.alexu.dispatch.repository;

import com.alexu.dispatch.dto.AdminDtos;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class OperatorRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public OperatorRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<String> findStatusById(long operatorId) {
        String sql = "SELECT status FROM operator WHERE operator_id = :operatorId";
        return jdbc.query(sql, Map.of("operatorId", operatorId), (rs, rowNum) -> rs.getString("status"))
                .stream()
                .findFirst();
    }

    public int updateStatus(long operatorId, String status) {
        String sql = "UPDATE operator SET status = :status WHERE operator_id = :operatorId";
        return jdbc.update(sql, Map.of("status", status, "operatorId", operatorId));
    }

    /**
     * High-frequency location endpoint: single parameterized UPSERT with zero extra reads.
     */
    public void upsertLocation(long operatorId, double latitude, double longitude) {
        String sql = """
                INSERT INTO operator_location (operator_id, location, recorded_at)
                VALUES (:operatorId, ST_PointFromText(:wkt, 4326), NOW())
                ON DUPLICATE KEY UPDATE
                    location = VALUES(location),
                    recorded_at = NOW()
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("operatorId", operatorId)
                .addValue("wkt", IncidentRepository.toWktPoint(latitude, longitude));
        jdbc.update(sql, params);
    }

    public List<AdminDtos.AdminOperatorView> findAllForAdmin() {
        String sql = """
                SELECT o.operator_id,
                       u.full_name,
                       u.email,
                       o.status,
                       CASE WHEN ol.location IS NOT NULL THEN ST_Latitude(ol.location)  ELSE NULL END AS latitude,
                       CASE WHEN ol.location IS NOT NULL THEN ST_Longitude(ol.location) ELSE NULL END AS longitude,
                       ol.recorded_at,
                       ia.assignment_id      AS active_assignment_id,
                       ia.active_incident_id AS active_incident_id
                  FROM operator o
                  JOIN user u ON u.id = o.operator_id
                  LEFT JOIN operator_location ol ON ol.operator_id = o.operator_id
                  LEFT JOIN incident_assignment ia ON ia.active_operator_id = o.operator_id
                 ORDER BY FIELD(o.status, 'BUSY', 'AVAILABLE', 'OFF_DUTY'), o.operator_id ASC
                """;
        return jdbc.query(sql, (rs, rowNum) -> {
            Timestamp rec = rs.getTimestamp("recorded_at");
            return new AdminDtos.AdminOperatorView(
                    rs.getLong("operator_id"),
                    rs.getString("full_name"),
                    rs.getString("email"),
                    rs.getString("status"),
                    getNullableDouble(rs, "latitude"),
                    getNullableDouble(rs, "longitude"),
                    rec != null ? rec.toLocalDateTime() : null,
                    getNullableLong(rs, "active_assignment_id"),
                    getNullableLong(rs, "active_incident_id")
            );
        });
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
