package com.alexu.dispatch.repository;

import com.alexu.dispatch.config.DispatchProperties;
import com.alexu.dispatch.dto.AdminDtos;
import com.alexu.dispatch.dto.OperatorDtos;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.CallableStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.Map;
import java.util.Optional;

@Repository
public class AssignmentRepository {

    public record AssignmentLifecycleRow(
            long assignmentId,
            long operatorId,
            long incidentId,
            Long activeIncidentId,
            Long activeOperatorId,
            String incidentStatus
    ) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedJdbc;

    public AssignmentRepository(JdbcTemplate jdbcTemplate, NamedParameterJdbcTemplate namedJdbc) {
        this.jdbcTemplate = jdbcTemplate;
        this.namedJdbc = namedJdbc;
    }

    /**
     * Calls the database stored procedure sp_dispatch_next_incident() via CallableStatement.
     * Must NOT be invoked inside an outer Spring @Transactional block because the stored
     * procedure sets READ COMMITTED isolation and manages its own START TRANSACTION / COMMIT.
     */
    public AdminDtos.DispatchAttemptResult callDispatchNextIncident() {
        return jdbcTemplate.execute((ConnectionCallback<AdminDtos.DispatchAttemptResult>) conn -> {
            try (CallableStatement cs = conn.prepareCall("{CALL sp_dispatch_next_incident()}")) {
                boolean hasResultSet = cs.execute();
                if (hasResultSet) {
                    try (ResultSet rs = cs.getResultSet()) {
                        if (rs != null && rs.next()) {
                            long assignmentIdRaw = rs.getLong("assignment_id");
                            boolean assignmentNull = rs.wasNull();
                            long incidentIdRaw = rs.getLong("incident_id");
                            boolean incidentNull = rs.wasNull();
                            long operatorIdRaw = rs.getLong("operator_id");
                            boolean operatorNull = rs.wasNull();
                            String status = rs.getString("dispatch_status");

                            if (!assignmentNull && !incidentNull && !operatorNull && "ASSIGNED".equals(status)) {
                                return AdminDtos.DispatchAttemptResult.assigned(
                                        assignmentIdRaw, incidentIdRaw, operatorIdRaw
                                );
                            }
                            return AdminDtos.DispatchAttemptResult.none(
                                    status != null ? status : "NOTHING_TO_ASSIGN",
                                    incidentNull ? null : incidentIdRaw
                            );
                        }
                    }
                }
                return AdminDtos.DispatchAttemptResult.none("NOTHING_TO_ASSIGN", null);
            }
        });
    }

    public Optional<OperatorDtos.ActiveAssignmentResponse> findActiveByOperatorId(
            long operatorId,
            DispatchProperties.Priority priority
    ) {
        String sql = """
                SELECT ia.assignment_id,
                       ia.operator_id,
                       i.incident_id,
                       i.status                  AS incident_status,
                       i.severity,
                       i.description,
                       ST_Latitude(i.location)   AS incident_lat,
                       ST_Longitude(i.location)  AS incident_lon,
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
                       i.created_at              AS incident_created_at,
                       ia.assigned_at,
                       ia.arrived_at
                  FROM incident_assignment ia
                  JOIN incident i ON i.incident_id = ia.incident_id
                 WHERE ia.active_operator_id = :operatorId
                """;

        MapSqlParameterSource params = IncidentRepository.priorityParams(priority)
                .addValue("operatorId", operatorId);

        return namedJdbc.query(sql, params, (rs, rowNum) -> {
            Timestamp createdAt = rs.getTimestamp("incident_created_at");
            Timestamp assignedAt = rs.getTimestamp("assigned_at");
            Timestamp arrivedAt = rs.getTimestamp("arrived_at");
            return new OperatorDtos.ActiveAssignmentResponse(
                    rs.getLong("assignment_id"),
                    rs.getLong("operator_id"),
                    rs.getLong("incident_id"),
                    rs.getString("incident_status"),
                    rs.getInt("severity"),
                    rs.getString("description"),
                    rs.getDouble("incident_lat"),
                    rs.getDouble("incident_lon"),
                    rs.getDouble("effective_priority"),
                    createdAt != null ? createdAt.toLocalDateTime() : null,
                    assignedAt != null ? assignedAt.toLocalDateTime() : null,
                    arrivedAt != null ? arrivedAt.toLocalDateTime() : null
            );
        }).stream().findFirst();
    }

    public Optional<AssignmentLifecycleRow> findForLifecycleAction(long assignmentId) {
        String sql = """
                SELECT ia.assignment_id,
                       ia.operator_id,
                       ia.incident_id,
                       ia.active_incident_id,
                       ia.active_operator_id,
                       i.status AS incident_status
                  FROM incident_assignment ia
                  JOIN incident i ON i.incident_id = ia.incident_id
                 WHERE ia.assignment_id = :assignmentId
                """;
        return namedJdbc.query(sql, Map.of("assignmentId", assignmentId), (rs, rowNum) -> {
            long actInc = rs.getLong("active_incident_id");
            Long activeIncidentId = rs.wasNull() ? null : actInc;
            long actOp = rs.getLong("active_operator_id");
            Long activeOperatorId = rs.wasNull() ? null : actOp;
            return new AssignmentLifecycleRow(
                    rs.getLong("assignment_id"),
                    rs.getLong("operator_id"),
                    rs.getLong("incident_id"),
                    activeIncidentId,
                    activeOperatorId,
                    rs.getString("incident_status")
            );
        }).stream().findFirst();
    }
}
