package com.alexu.dispatch.controller;

import com.alexu.dispatch.auth.AuthenticatedUser;
import com.alexu.dispatch.dto.OperatorDtos;
import com.alexu.dispatch.service.OperatorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "3. Operator Operations", description = "Duty toggle, live GPS pings, active mission view, arrive & resolve")
public class OperatorController {

    private final OperatorService operatorService;

    public OperatorController(OperatorService operatorService) {
        this.operatorService = operatorService;
    }

    @PostMapping("/api/operators/duty/on")
    @Operation(summary = "Go ON duty (AVAILABLE), optionally seeding GPS location, and trigger assignment")
    public ResponseEntity<OperatorDtos.DutyStatusResponse> dutyOn(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody(required = false) OperatorDtos.DutyOnRequest request
    ) {
        return ResponseEntity.ok(operatorService.goOnDuty(user.userId(), request));
    }

    @PostMapping("/api/operators/duty/off")
    @Operation(summary = "Go OFF duty (blocked by DB trigger with HTTP 409 if currently on an active assignment)")
    public ResponseEntity<OperatorDtos.DutyStatusResponse> dutyOff(
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return ResponseEntity.ok(operatorService.goOffDuty(user.userId()));
    }

    @PostMapping("/api/operators/location")
    @Operation(summary = "High-frequency GPS location update (single cheap UPSERT, zero extra reads)")
    public ResponseEntity<OperatorDtos.LocationUpdateResponse> updateLocation(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody OperatorDtos.LocationUpdateRequest request
    ) {
        return ResponseEntity.ok(operatorService.updateLocation(user.userId(), request));
    }

    @GetMapping("/api/operators/me/assignment")
    @Operation(summary = "Get the logged-in operator's currently active assignment with incident details")
    public ResponseEntity<OperatorDtos.ActiveAssignmentResponse> getMyAssignment(
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return ResponseEntity.ok(operatorService.getCurrentAssignment(user.userId()));
    }

    @PostMapping("/api/assignments/{id}/arrive")
    @Operation(summary = "Mark active assignment as ARRIVED (enforces ASSIGNED -> ARRIVED)")
    public ResponseEntity<OperatorDtos.AssignmentActionResponse> arrive(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("id") long assignmentId
    ) {
        return ResponseEntity.ok(operatorService.markArrived(assignmentId, user.userId()));
    }

    @PostMapping("/api/assignments/{id}/resolve")
    @Operation(summary = "Mark active assignment as RESOLVED (enforces ARRIVED -> RESOLVED), frees operator, triggers next dispatch")
    public ResponseEntity<OperatorDtos.AssignmentActionResponse> resolve(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("id") long assignmentId
    ) {
        return ResponseEntity.ok(operatorService.markResolved(assignmentId, user.userId()));
    }
}
