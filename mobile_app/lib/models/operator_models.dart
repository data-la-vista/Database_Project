import 'package:latlong2/latlong.dart';

import '../utils/formatters.dart';
import 'incident_models.dart';

/// Operator DTOs mirroring Spring Boot `OperatorDtos.java`.
/// Provided by Student 3 so Student 4 can build `screens/operator/` immediately.
class DutyStatusResponse {
  const DutyStatusResponse({
    required this.operatorId,
    required this.status,
    required this.assignmentsTriggered,
  });

  final int operatorId;
  final String status;
  final int assignmentsTriggered;

  factory DutyStatusResponse.fromJson(Map<String, dynamic> json) {
    return DutyStatusResponse(
      operatorId: (json['operatorId'] as num).toInt(),
      status: (json['status'] as String?) ?? 'OFF_DUTY',
      assignmentsTriggered: (json['assignmentsTriggered'] as num?)?.toInt() ?? 0,
    );
  }
}

class LocationUpdateResponse {
  const LocationUpdateResponse({
    required this.operatorId,
    required this.latitude,
    required this.longitude,
    required this.message,
  });

  final int operatorId;
  final double latitude;
  final double longitude;
  final String message;

  factory LocationUpdateResponse.fromJson(Map<String, dynamic> json) {
    return LocationUpdateResponse(
      operatorId: (json['operatorId'] as num).toInt(),
      latitude: (json['latitude'] as num).toDouble(),
      longitude: (json['longitude'] as num).toDouble(),
      message: (json['message'] as String?) ?? 'Location updated',
    );
  }
}

class ActiveAssignmentResponse {
  const ActiveAssignmentResponse({
    required this.assignmentId,
    required this.operatorId,
    required this.incidentId,
    required this.incidentStatus,
    required this.severity,
    required this.description,
    required this.incidentLatitude,
    required this.incidentLongitude,
    required this.effectivePriority,
    this.incidentCreatedAt,
    this.assignedAt,
    this.arrivedAt,
  });

  final int assignmentId;
  final int operatorId;
  final int incidentId;
  final IncidentStatus incidentStatus;
  final int severity;
  final String description;
  final double incidentLatitude;
  final double incidentLongitude;
  final double effectivePriority;
  final DateTime? incidentCreatedAt;
  final DateTime? assignedAt;
  final DateTime? arrivedAt;

  LatLng get incidentLocation => LatLng(incidentLatitude, incidentLongitude);

  factory ActiveAssignmentResponse.fromJson(Map<String, dynamic> json) {
    return ActiveAssignmentResponse(
      assignmentId: (json['assignmentId'] as num).toInt(),
      operatorId: (json['operatorId'] as num).toInt(),
      incidentId: (json['incidentId'] as num).toInt(),
      incidentStatus:
          IncidentStatus.fromWire(json['incidentStatus'] as String?),
      severity: (json['severity'] as num).toInt().clamp(1, 5),
      description: (json['description'] as String?) ?? '',
      incidentLatitude: (json['incidentLatitude'] as num).toDouble(),
      incidentLongitude: (json['incidentLongitude'] as num).toDouble(),
      effectivePriority: (json['effectivePriority'] as num?)?.toDouble() ?? 0.0,
      incidentCreatedAt: Formatters.parseDateTime(json['incidentCreatedAt']),
      assignedAt: Formatters.parseDateTime(json['assignedAt']),
      arrivedAt: Formatters.parseDateTime(json['arrivedAt']),
    );
  }
}

class AssignmentActionResponse {
  const AssignmentActionResponse({
    required this.assignmentId,
    required this.incidentId,
    required this.operatorId,
    required this.incidentStatus,
    required this.operatorStatus,
    required this.nextAssignmentsTriggered,
  });

  final int assignmentId;
  final int incidentId;
  final int operatorId;
  final IncidentStatus incidentStatus;
  final String operatorStatus;
  final int nextAssignmentsTriggered;

  factory AssignmentActionResponse.fromJson(Map<String, dynamic> json) {
    return AssignmentActionResponse(
      assignmentId: (json['assignmentId'] as num).toInt(),
      incidentId: (json['incidentId'] as num).toInt(),
      operatorId: (json['operatorId'] as num).toInt(),
      incidentStatus:
          IncidentStatus.fromWire(json['incidentStatus'] as String?),
      operatorStatus: (json['operatorStatus'] as String?) ?? 'AVAILABLE',
      nextAssignmentsTriggered:
          (json['nextAssignmentsTriggered'] as num?)?.toInt() ?? 0,
    );
  }
}
