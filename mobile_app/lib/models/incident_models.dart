import 'package:latlong2/latlong.dart';

import '../utils/formatters.dart';

enum IncidentStatus {
  pending('PENDING'),
  assigned('ASSIGNED'),
  arrived('ARRIVED'),
  resolved('RESOLVED');

  const IncidentStatus(this.wireValue);
  final String wireValue;

  bool get isActive => this != IncidentStatus.resolved;

  int get stepIndex {
    switch (this) {
      case IncidentStatus.pending:
        return 0;
      case IncidentStatus.assigned:
        return 1;
      case IncidentStatus.arrived:
        return 2;
      case IncidentStatus.resolved:
        return 3;
    }
  }

  static IncidentStatus fromWire(String? value) {
    switch ((value ?? '').toUpperCase()) {
      case 'ASSIGNED':
        return IncidentStatus.assigned;
      case 'ARRIVED':
        return IncidentStatus.arrived;
      case 'RESOLVED':
        return IncidentStatus.resolved;
      case 'PENDING':
      default:
        return IncidentStatus.pending;
    }
  }
}

class AssignedOperatorSummary {
  const AssignedOperatorSummary({
    required this.assignmentId,
    required this.operatorId,
    required this.operatorName,
    required this.operatorStatus,
    this.operatorLatitude,
    this.operatorLongitude,
    this.assignedAt,
    this.arrivedAt,
    this.resolvedAt,
  });

  final int assignmentId;
  final int operatorId;
  final String operatorName;
  final String operatorStatus;
  final double? operatorLatitude;
  final double? operatorLongitude;
  final DateTime? assignedAt;
  final DateTime? arrivedAt;
  final DateTime? resolvedAt;

  LatLng? get location {
    if (operatorLatitude == null || operatorLongitude == null) return null;
    return LatLng(operatorLatitude!, operatorLongitude!);
  }

  factory AssignedOperatorSummary.fromJson(Map<String, dynamic> json) {
    return AssignedOperatorSummary(
      assignmentId: (json['assignmentId'] as num).toInt(),
      operatorId: (json['operatorId'] as num).toInt(),
      operatorName: (json['operatorName'] as String?) ?? 'Response Unit',
      operatorStatus: (json['operatorStatus'] as String?) ?? 'BUSY',
      operatorLatitude: (json['operatorLatitude'] as num?)?.toDouble(),
      operatorLongitude: (json['operatorLongitude'] as num?)?.toDouble(),
      assignedAt: Formatters.parseDateTime(json['assignedAt']),
      arrivedAt: Formatters.parseDateTime(json['arrivedAt']),
      resolvedAt: Formatters.parseDateTime(json['resolvedAt']),
    );
  }
}

class IncidentRecord {
  const IncidentRecord({
    required this.incidentId,
    required this.citizenId,
    required this.latitude,
    required this.longitude,
    required this.severity,
    required this.description,
    required this.status,
    required this.effectivePriority,
    this.createdAt,
    this.virtualCreatedAt,
    this.assignment,
  });

  final int incidentId;
  final int citizenId;
  final double latitude;
  final double longitude;
  final int severity;
  final String description;
  final IncidentStatus status;
  final double effectivePriority;
  final DateTime? createdAt;
  final DateTime? virtualCreatedAt;
  final AssignedOperatorSummary? assignment;

  LatLng get location => LatLng(latitude, longitude);

  bool get isActive => status.isActive;

  Duration? get responseDuration {
    if (createdAt == null) return null;
    final end = assignment?.arrivedAt ?? assignment?.resolvedAt;
    if (end == null) return null;
    final diff = end.difference(createdAt!);
    return diff.isNegative ? Duration.zero : diff;
  }

  IncidentRecord copyWith({
    IncidentStatus? status,
    double? effectivePriority,
    AssignedOperatorSummary? assignment,
  }) {
    return IncidentRecord(
      incidentId: incidentId,
      citizenId: citizenId,
      latitude: latitude,
      longitude: longitude,
      severity: severity,
      description: description,
      status: status ?? this.status,
      effectivePriority: effectivePriority ?? this.effectivePriority,
      createdAt: createdAt,
      virtualCreatedAt: virtualCreatedAt,
      assignment: assignment ?? this.assignment,
    );
  }

  factory IncidentRecord.fromJson(Map<String, dynamic> json) {
    final assignmentJson = json['assignment'];
    return IncidentRecord(
      incidentId: (json['incidentId'] as num).toInt(),
      citizenId: (json['citizenId'] as num).toInt(),
      latitude: (json['latitude'] as num).toDouble(),
      longitude: (json['longitude'] as num).toDouble(),
      severity: (json['severity'] as num).toInt().clamp(1, 5),
      description: (json['description'] as String?) ?? '',
      status: IncidentStatus.fromWire(json['status'] as String?),
      effectivePriority: (json['effectivePriority'] as num?)?.toDouble() ?? 0.0,
      createdAt: Formatters.parseDateTime(json['createdAt']),
      virtualCreatedAt: Formatters.parseDateTime(json['virtualCreatedAt']),
      assignment: assignmentJson is Map<String, dynamic>
          ? AssignedOperatorSummary.fromJson(assignmentJson)
          : null,
    );
  }
}

class CreateIncidentPayload {
  const CreateIncidentPayload({
    required this.latitude,
    required this.longitude,
    required this.severity,
    required this.description,
  });

  final double latitude;
  final double longitude;
  final int severity;
  final String description;

  Map<String, dynamic> toJson() => {
        'latitude': latitude,
        'longitude': longitude,
        'severity': severity,
        'description': description.trim(),
      };
}
