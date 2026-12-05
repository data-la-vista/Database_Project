package com.alexu.dispatch.repository;

import com.alexu.dispatch.auth.Role;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Repository
public class UserRepository {

    public record UserRow(
            long id,
            Role role,
            String fullName,
            String email,
            String passwordHash
    ) {
    }

    private static final RowMapper<UserRow> USER_ROW_MAPPER = (rs, rowNum) -> new UserRow(
            rs.getLong("id"),
            Role.valueOf(rs.getString("role")),
            rs.getString("full_name"),
            rs.getString("email"),
            rs.getString("password")
    );

    private final NamedParameterJdbcTemplate jdbc;

    public UserRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UserRow> findByEmail(String email) {
        String sql = """
                SELECT id, role, full_name, email, password
                  FROM user
                 WHERE email = :email
                """;
        return jdbc.query(sql, Map.of("email", email), USER_ROW_MAPPER)
                .stream()
                .findFirst();
    }

    public Optional<UserRow> findById(long id) {
        String sql = """
                SELECT id, role, full_name, email, password
                  FROM user
                 WHERE id = :id
                """;
        return jdbc.query(sql, Map.of("id", id), USER_ROW_MAPPER)
                .stream()
                .findFirst();
    }

    public boolean existsByEmail(String email) {
        String sql = "SELECT COUNT(*) FROM user WHERE email = :email";
        Integer count = jdbc.queryForObject(sql, Map.of("email", email), Integer.class);
        return count != null && count > 0;
    }

    public long insertUser(Role role, String fullName, String email, String passwordHash) {
        String sql = """
                INSERT INTO user (role, full_name, email, password)
                VALUES (:role, :fullName, :email, :password)
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("role", role.name())
                .addValue("fullName", fullName)
                .addValue("email", email)
                .addValue("password", passwordHash);
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(sql, params, keyHolder, new String[]{"id"});
        return Objects.requireNonNull(keyHolder.getKey(), "Failed to retrieve generated user id").longValue();
    }

    public void insertCitizen(long citizenId, String phoneNumber) {
        String sql = """
                INSERT INTO citizen (citizen_id, phone_number)
                VALUES (:citizenId, :phoneNumber)
                """;
        jdbc.update(sql, Map.of("citizenId", citizenId, "phoneNumber", phoneNumber));
    }

    public void insertOperator(long operatorId) {
        String sql = """
                INSERT INTO operator (operator_id, status)
                VALUES (:operatorId, 'OFF_DUTY')
                """;
        jdbc.update(sql, Map.of("operatorId", operatorId));
    }
}
