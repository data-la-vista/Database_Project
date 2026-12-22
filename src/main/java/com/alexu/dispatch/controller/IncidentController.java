package com.alexu.dispatch.controller;

import com.alexu.dispatch.auth.AuthenticatedUser;
import com.alexu.dispatch.dto.IncidentDtos;
import com.alexu.dispatch.service.IncidentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/incidents")
@Tag(name = "2. Citizen Incidents", description = "Report emergencies and track incident dispatch status")
public class IncidentController {

    private final IncidentService incidentService;

    public IncidentController(IncidentService incidentService) {
        this.incidentService = incidentService;
    }

    @PostMapping
    @Operation(summary = "Report a new emergency incident (CITIZEN) and immediately trigger assignment")
    public ResponseEntity<IncidentDtos.IncidentResponse> createIncident(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody IncidentDtos.CreateIncidentRequest request
    ) {
        IncidentDtos.IncidentResponse created = incidentService.reportIncident(user.userId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/mine")
    @Operation(summary = "List all incidents reported by the logged-in CITIZEN")
    public ResponseEntity<List<IncidentDtos.IncidentResponse>> getMyIncidents(
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return ResponseEntity.ok(incidentService.getMyIncidents(user.userId()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get incident details and assigned operator (owner CITIZEN or ADMIN only)")
    public ResponseEntity<IncidentDtos.IncidentResponse> getIncidentById(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("id") long incidentId
    ) {
        return ResponseEntity.ok(incidentService.getIncident(incidentId, user));
    }
}
