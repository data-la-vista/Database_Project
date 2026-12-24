package com.alexu.dispatch.service;

import com.alexu.dispatch.config.DispatchProperties;
import com.alexu.dispatch.dto.AdminDtos;
import com.alexu.dispatch.dto.IncidentDtos;
import com.alexu.dispatch.repository.IncidentRepository;
import com.alexu.dispatch.repository.OperatorRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class AdminService {

    private final IncidentRepository incidentRepository;
    private final OperatorRepository operatorRepository;
    private final AssignmentService assignmentService;
    private final DispatchProperties properties;

    public AdminService(
            IncidentRepository incidentRepository,
            OperatorRepository operatorRepository,
            AssignmentService assignmentService,
            DispatchProperties properties
    ) {
        this.incidentRepository = incidentRepository;
        this.operatorRepository = operatorRepository;
        this.assignmentService = assignmentService;
        this.properties = properties;
    }

    public List<IncidentDtos.IncidentResponse> getAllIncidents() {
        return incidentRepository.findAllForAdmin(properties.getPriority());
    }

    public List<AdminDtos.AdminOperatorView> getAllOperators() {
        return operatorRepository.findAllForAdmin();
    }

    public AdminDtos.AdminStatsResponse getStats() {
        return incidentRepository.getAdminStats();
    }

    public AdminDtos.AdminAnalyticsResponse getAnalytics() {
        return incidentRepository.getAdminAnalytics();
    }

    public AdminDtos.DispatchAttemptResult runSingleAssignment() {
        return assignmentService.assignNext();
    }

    public AdminDtos.BatchDispatchResponse runBatchAssignment() {
        List<AdminDtos.DispatchAttemptResult> matches = assignmentService.assignUntilExhausted();
        return new AdminDtos.BatchDispatchResponse(matches.size(), matches);
    }
}
