import 'dart:convert';

import '../utils/formatters.dart';

/// Parsed real-time WebSocket event pushed by Student 1's server.
///
/// Supports Student 1's envelope:
///   `{ "type": "INCIDENT_UPDATED", "payload": { ... }, "timestamp": "...Z" }`
/// as well as the original contract wrapper (`data`) and flat payloads:
///   `{ "type": "incident_updated", "data": { ... } }`
///   `{ "type": "incident_updated", "incidentId": 1042, ... }`
class WsEvent {
  const WsEvent({
    required this.type,
    required this.payload,
    required this.raw,
    this.timestamp,
  });

  /// Event types emitted by Student 1's backend (normalized to lowercase):
  static const String assignmentCreated = 'assignment_created';
  static const String incidentUpdated = 'incident_updated';
  static const String operatorLocation = 'operator_location';
  static const String operatorStatus = 'operator_status';

  /// Original contract event names (kept for compatibility):
  static const String incidentAssigned = 'incident_assigned';
  static const String incidentCreated = 'incident_created';
  static const String assignmentCleared = 'assignment_cleared';

  final String type;
  final Map<String, dynamic> payload;
  final Map<String, dynamic> raw;
  final DateTime? timestamp;

  bool get isAssignmentEvent =>
      type == assignmentCreated || type == incidentAssigned;

  int? get assignmentId => _readInt('assignmentId') ?? _readInt('assignment_id');
  int? get incidentId => _readInt('incidentId') ?? _readInt('incident_id');
  int? get operatorId =>
      _readInt('operatorId') ??
      _readInt('operator_id') ??
      _readInt('operatorUserId') ??
      _readInt('operator_user_id');
  int? get citizenId =>
      _readInt('citizenId') ??
      _readInt('citizen_id') ??
      _readInt('citizenUserId') ??
      _readInt('citizen_user_id');
  String? get status => payload['status'] as String?;
  int? get severity => _readInt('severity');
  String? get description => payload['description'] as String?;
  bool? get onDuty => payload['onDuty'] as bool?;

  double? get operatorLatitude =>
      _readDouble('operatorLatitude') ??
      _readDouble('latitude') ??
      _readDouble('lat');

  double? get operatorLongitude =>
      _readDouble('operatorLongitude') ??
      _readDouble('longitude') ??
      _readDouble('lon') ??
      _readDouble('lng');

  int? _readInt(String key) {
    final val = payload[key];
    if (val is num) return val.toInt();
    if (val is String) return int.tryParse(val);
    return null;
  }

  double? _readDouble(String key) {
    final val = payload[key];
    if (val is num) return val.toDouble();
    if (val is String) return double.tryParse(val);
    return null;
  }

  static WsEvent? tryParse(dynamic message) {
    try {
      final decoded = message is String ? jsonDecode(message) : message;
      if (decoded is! Map) return null;
      final map = Map<String, dynamic>.from(decoded);
      final rawType = map['type'] ?? map['event'];
      if (rawType is! String || rawType.trim().isEmpty) return null;
      final data = map['data'] ?? map['payload'];
      final payload = data is Map
          ? Map<String, dynamic>.from(data)
          : Map<String, dynamic>.from(map);
      return WsEvent(
        type: rawType.trim().toLowerCase(),
        payload: payload,
        raw: map,
        timestamp: Formatters.parseDateTime(map['timestamp']),
      );
    } catch (_) {
      return null;
    }
  }
}
