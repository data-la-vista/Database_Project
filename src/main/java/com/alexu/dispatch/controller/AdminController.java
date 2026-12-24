package com.alexu.dispatch.controller;

import com.alexu.dispatch.dto.AdminDtos;
import com.alexu.dispatch.dto.IncidentDtos;
import com.alexu.dispatch.service.AdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
@Tag(name = "4. Admin & Dispatch Control", description = "Live state views, statistics, and direct assignment triggers (ADMIN only)")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/incidents")
    @Operation(summary = "List all incidents with current status, effective priority, and assigned operator")
    public ResponseEntity<List<IncidentDtos.IncidentResponse>> getAllIncidents() {
        return ResponseEntity.ok(adminService.getAllIncidents());
    }

    @GetMapping("/operators")
    @Operation(summary = "List all operators with current duty status, last GPS coordinates, and active mission")
    public ResponseEntity<List<AdminDtos.AdminOperatorView>> getAllOperators() {
        return ResponseEntity.ok(adminService.getAllOperators());
    }

    @GetMapping("/stats")
    @Operation(summary = "Phase 1 summary statistics: counts by status and average wait times")
    public ResponseEntity<AdminDtos.AdminStatsResponse> getStats() {
        return ResponseEntity.ok(adminService.getStats());
    }

    @GetMapping("/analytics")
    @Operation(summary = "Phase 2 SQL view analytics: min/max/avg response times, incidents per hour, and unit utilization")
    public ResponseEntity<AdminDtos.AdminAnalyticsResponse> getAnalytics() {
        return ResponseEntity.ok(adminService.getAnalytics());
    }

    @PostMapping("/assign/run")
    @Operation(summary = "Fire a direct assignment attempt (single by default for concurrency proof, or ?drain=true for batch)")
    public ResponseEntity<?> runAssignment(
            @RequestParam(name = "drain", defaultValue = "false") boolean drain
    ) {
        if (drain) {
            return ResponseEntity.ok(adminService.runBatchAssignment());
        }
        return ResponseEntity.ok(adminService.runSingleAssignment());
    }
}
