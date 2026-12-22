package com.alexu.dispatch.service;

import com.alexu.dispatch.auth.AuthenticatedUser;
import com.alexu.dispatch.auth.Role;
import com.alexu.dispatch.config.DispatchProperties;
import com.alexu.dispatch.dto.IncidentDtos;
import com.alexu.dispatch.exception.ForbiddenException;
import com.alexu.dispatch.exception.NotFoundException;
import com.alexu.dispatch.repository.IncidentRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class IncidentService {

    private final IncidentRepository incidentRepository;
    private final AssignmentService assignmentService;
    private final DispatchProperties properties;

    public IncidentService(
            IncidentRepository incidentRepository,
            AssignmentService assignmentService,
            DispatchProperties properties
    ) {
        this.incidentRepository = incidentRepository;
        this.assignmentService = assignmentService;
        this.properties = properties;
    }

    public IncidentDtos.IncidentResponse reportIncident(long citizenId, IncidentDtos.CreateIncidentRequest req) {
        long incidentId = incidentRepository.insertIncident(
                citizenId,
                req.latitude(),
                req.longitude(),
                req.severity(),
                req.description().trim()
        );

        // Immediately attempt assignment (and drain any other matchable pairs up to batch cap)
        assignmentService.assignUntilExhausted();

        return incidentRepository.findById(incidentId, properties.getPriority())
                .orElseThrow(() -> new NotFoundException("Incident " + incidentId + " not found after insert."));
    }

    public IncidentDtos.IncidentResponse getIncident(long incidentId, AuthenticatedUser viewer) {
        IncidentDtos.IncidentResponse incident = incidentRepository.findById(incidentId, properties.getPriority())
                .orElseThrow(() -> new NotFoundException("Incident " + incidentId + " not found."));

        if (viewer.role() != Role.ADMIN && incident.citizenId() != viewer.userId()) {
            throw new ForbiddenException("You are not authorized to view this incident.");
        }
        return incident;
    }

    public List<IncidentDtos.IncidentResponse> getMyIncidents(long citizenId) {
        return incidentRepository.findByCitizenId(citizenId, properties.getPriority());
    }
}
