package com.alexu.dispatch;

import com.alexu.dispatch.auth.JwtAuthenticationFilter;
import com.alexu.dispatch.auth.JwtService;
import com.alexu.dispatch.auth.Role;
import com.alexu.dispatch.config.DispatchProperties;
import com.alexu.dispatch.config.SecurityConfig;
import com.alexu.dispatch.controller.AdminController;
import com.alexu.dispatch.controller.AuthController;
import com.alexu.dispatch.controller.IncidentController;
import com.alexu.dispatch.controller.OperatorController;
import com.alexu.dispatch.dto.AdminDtos;
import com.alexu.dispatch.dto.AuthDtos;
import com.alexu.dispatch.dto.IncidentDtos;
import com.alexu.dispatch.dto.OperatorDtos;
import com.alexu.dispatch.exception.ForbiddenException;
import com.alexu.dispatch.exception.GlobalExceptionHandler;
import com.alexu.dispatch.service.AdminService;
import com.alexu.dispatch.service.AuthService;
import com.alexu.dispatch.service.IncidentService;
import com.alexu.dispatch.service.LoadTestRunnerService;
import com.alexu.dispatch.service.OperatorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.UncategorizedDataAccessException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        AuthController.class,
        IncidentController.class,
        OperatorController.class,
        AdminController.class
})
@Import({
        SecurityConfig.class,
        JwtService.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class
})
class WebSecurityAndControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private IncidentService incidentService;

    @MockitoBean
    private OperatorService operatorService;

    @MockitoBean
    private AdminService adminService;

    @MockitoBean
    private LoadTestRunnerService loadTestRunnerService;

    private String citizenToken;
    private String operatorToken;
    private String adminToken;

    @BeforeEach
    void setUpTokens() {
        citizenToken = jwtService.generateToken(1021L, "citizen@example.com", Role.CITIZEN);
        operatorToken = jwtService.generateToken(21L, "operator@example.com", Role.OPERATOR);
        adminToken = jwtService.generateToken(1L, "admin@example.com", Role.ADMIN);
    }

    @Test
    void unauthenticatedRequestReturns401JsonError() throws Exception {
        mockMvc.perform(get("/api/admin/stats"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void citizenCannotAccessAdminOrOperatorEndpoints() throws Exception {
        mockMvc.perform(get("/api/admin/incidents")
                        .header("Authorization", "Bearer " + citizenToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(post("/api/operators/duty/on")
                        .header("Authorization", "Bearer " + citizenToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void operatorCannotReportIncidentOrAccessAdminEndpoints() throws Exception {
        mockMvc.perform(post("/api/incidents")
                        .header("Authorization", "Bearer " + operatorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"latitude":31.2001,"longitude":29.9187,"severity":5,"description":"Fire"}
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/assign/run")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void signupAdminReturns403Forbidden() throws Exception {
        when(authService.signup(any()))
                .thenThrow(new ForbiddenException("ADMIN accounts cannot be registered via signup."));

        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Fake","email":"fake@example.com","password":"Password123","role":"ADMIN"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void incidentValidationRejectsOutOfRangeSeverityWith400() throws Exception {
        mockMvc.perform(post("/api/incidents")
                        .header("Authorization", "Bearer " + citizenToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"latitude":31.2001,"longitude":29.9187,"severity":9,"description":"Bad severity"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.severity").exists());
    }

    @Test
    void citizenCanReportIncidentAndReceive201() throws Exception {
        var response = new IncidentDtos.IncidentResponse(
                10L, 1021L, 31.2001, 29.9187, 5, "Cardiac arrest", "ASSIGNED",
                LocalDateTime.now(), LocalDateTime.now().minusSeconds(200), 50.0, null
        );
        when(incidentService.reportIncident(eq(1021L), any())).thenReturn(response);

        mockMvc.perform(post("/api/incidents")
                        .header("Authorization", "Bearer " + citizenToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"latitude":31.2001,"longitude":29.9187,"severity":5,"description":"Cardiac arrest"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.incidentId").value(10))
                .andExpect(jsonPath("$.status").value("ASSIGNED"));
    }

    @Test
    void triggerSqlState45000MapsTo409Conflict() throws Exception {
        SQLException triggerEx = new SQLException(
                "Condition failed: Operator trying to abandon the incident assignment", "45000", 1644
        );
        when(operatorService.goOffDuty(21L))
                .thenThrow(new UncategorizedDataAccessException("trigger blocked", triggerEx) {});

        mockMvc.perform(post("/api/operators/duty/off")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DB_RULE_VIOLATION"))
                .andExpect(jsonPath("$.message").value("Condition failed: Operator trying to abandon the incident assignment"));
    }

    @Test
    void operatorLocationAndLifecycleEndpointsWork() throws Exception {
        when(operatorService.updateLocation(eq(21L), any()))
                .thenReturn(new OperatorDtos.LocationUpdateResponse(21L, 31.2001, 29.9187, "Location updated"));
        when(operatorService.markArrived(5L, 21L))
                .thenReturn(new OperatorDtos.AssignmentActionResponse(5L, 10L, 21L, "ARRIVED", "BUSY", 0));
        when(operatorService.markResolved(5L, 21L))
                .thenReturn(new OperatorDtos.AssignmentActionResponse(5L, 10L, 21L, "RESOLVED", "AVAILABLE", 1));

        mockMvc.perform(post("/api/operators/location")
                        .header("Authorization", "Bearer " + operatorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"latitude":31.2001,"longitude":29.9187}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.operatorId").value(21));

        mockMvc.perform(post("/api/assignments/5/arrive")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incidentStatus").value("ARRIVED"));

        mockMvc.perform(post("/api/assignments/5/resolve")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incidentStatus").value("RESOLVED"))
                .andExpect(jsonPath("$.nextAssignmentsTriggered").value(1));
    }

    @Test
    void adminEndpointsWorkWithAdminToken() throws Exception {
        when(adminService.getStats()).thenReturn(new AdminDtos.AdminStatsResponse(
                100L, Map.of("PENDING", 80L, "ASSIGNED", 20L, "ARRIVED", 0L, "RESOLVED", 0L),
                20L, Map.of("OFF_DUTY", 0L, "AVAILABLE", 0L, "BUSY", 20L),
                20L, 12.5, 45.0
        ));
        when(adminService.runSingleAssignment()).thenReturn(AdminDtos.DispatchAttemptResult.assigned(1L, 10L, 21L));
        when(authService.login(any())).thenReturn(new AuthDtos.AuthResponse(
                adminToken, "Bearer", 86400000L, new AuthDtos.UserSummary(1L, "Zaid", "admin@example.com", Role.ADMIN)
        ));

        mockMvc.perform(get("/api/admin/stats")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeAssignments").value(20));

        mockMvc.perform(post("/api/admin/assign/run")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigned").value(true))
                .andExpect(jsonPath("$.assignmentId").value(1));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"admin@example.com","password":"Admin@1234"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("ADMIN"));
    }

    @Test
    void adminAnalyticsEndpointRequiresAdminAndReturnsViewMetrics() throws Exception {
        var analytics = new AdminDtos.AdminAnalyticsResponse(
                new AdminDtos.ResponseTimeMetrics(20, 15, 10, 1.0, 18.0, 5.5, 12.0, 95.0, 38.4, 25.0, 140.0, 62.0),
                List.of(new AdminDtos.HourlyIncidentBucket("2026-12-23 22:00:00", 42, 11, 30, 3.45)),
                new AdminDtos.FleetUtilizationMetrics(20, 16, 12, 4, 4, 75.0, 60.0, 48.25),
                List.of(new AdminDtos.OperatorUtilizationRow(21L, "Lily Morgan", "BUSY", 5, 4, 1, 600, 1000, 60.0))
        );
        when(adminService.getAnalytics()).thenReturn(analytics);

        mockMvc.perform(get("/api/admin/analytics")
                        .header("Authorization", "Bearer " + citizenToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/analytics")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.responseTimes.minResponseTimeSeconds").value(12.0))
                .andExpect(jsonPath("$.responseTimes.maxResponseTimeSeconds").value(95.0))
                .andExpect(jsonPath("$.incidentsPerHour[0].incidentCount").value(42))
                .andExpect(jsonPath("$.fleetUtilization.instantUtilizationPercent").value(75.0));
    }
}
