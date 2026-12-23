import 'package:flutter_test/flutter_test.dart';

import 'package:dispatch_mobile/models/auth_models.dart';
import 'package:dispatch_mobile/models/incident_models.dart';
import 'package:dispatch_mobile/models/ws_event.dart';
import 'package:dispatch_mobile/theme/obsidian_theme.dart';
import 'package:dispatch_mobile/utils/formatters.dart';

void main() {
  group('Auth & Incident Models', () {
    test('parses AuthSession matching Spring Boot AuthResponse', () {
      final session = AuthSession.fromJson({
        'token': 'jwt.token.value',
        'tokenType': 'Bearer',
        'expiresInMs': 86400000,
        'user': {
          'id': 1021,
          'fullName': 'Ananya Young',
          'email': 'ananya.young.1021@gmail.com',
          'role': 'CITIZEN',
        },
      });

      expect(session.token, 'jwt.token.value');
      expect(session.user.id, 1021);
      expect(session.user.role, UserRole.citizen);
    });

    test('parses IncidentRecord with nested AssignedOperatorSummary', () {
      final record = IncidentRecord.fromJson({
        'incidentId': 1042,
        'citizenId': 1021,
        'latitude': 31.2001,
        'longitude': 29.9187,
        'severity': 4,
        'description': 'Multi-vehicle collision near Stanley Bridge.',
        'status': 'ASSIGNED',
        'createdAt': '2026-12-22T04:00:00',
        'effectivePriority': 41.5,
        'assignment': {
          'assignmentId': 88,
          'operatorId': 21,
          'operatorName': 'Lily Morgan',
          'operatorStatus': 'BUSY',
          'operatorLatitude': 31.2030,
          'operatorLongitude': 29.9200,
          'assignedAt': '2026-12-22T04:00:12',
        },
      });

      expect(record.incidentId, 1042);
      expect(record.status, IncidentStatus.assigned);
      expect(record.status.stepIndex, 1);
      expect(record.isActive, isTrue);
      expect(record.assignment?.operatorCodeCheck, 21);
    });
  });

  group('WsEvent parsing', () {
    test('parses wrapped and flat JSON payloads', () {
      final wrapped = WsEvent.tryParse(
        '{"type":"incident_updated","data":{"incidentId":1042,"status":"ARRIVED"}}',
      );
      expect(wrapped, isNotNull);
      expect(wrapped!.type, WsEvent.incidentUpdated);
      expect(wrapped.incidentId, 1042);
      expect(wrapped.status, 'ARRIVED');

      final flat = WsEvent.tryParse(
        '{"type":"operator_location","operatorId":21,"lat":31.201,"lon":29.919}',
      );
      expect(flat, isNotNull);
      expect(flat!.operatorId, 21);
      expect(flat.operatorLatitude, closeTo(31.201, 0.0001));
      expect(flat.operatorLongitude, closeTo(29.919, 0.0001));
    });

    test('parses backend WsMessage shapes with payload and *UserId', () {
      final assigned = WsEvent.tryParse(
        '{"type":"ASSIGNMENT_CREATED","payload":{"incidentId":1042,"operatorUserId":21,"citizenUserId":1021,"lat":31.2001,"lng":29.9187,"severity":4,"description":"Fire"},"timestamp":"2026-12-23T04:15:00Z"}',
      );
      expect(assigned, isNotNull);
      expect(assigned!.type, WsEvent.assignmentCreated);
      expect(assigned.isAssignmentEvent, isTrue);
      expect(assigned.incidentId, 1042);
      expect(assigned.operatorId, 21);
      expect(assigned.citizenId, 1021);
      expect(assigned.operatorLatitude, closeTo(31.2001, 0.0001));
      expect(assigned.operatorLongitude, closeTo(29.9187, 0.0001));
      expect(assigned.severity, 4);
      expect(assigned.description, 'Fire');
      expect(assigned.timestamp, isNotNull);

      final updated = WsEvent.tryParse(
        '{"type":"INCIDENT_UPDATED","payload":{"incidentId":1042,"citizenUserId":1021,"operatorUserId":21,"status":"ARRIVED","lat":31.2001,"lng":29.9187,"severity":4},"timestamp":"2026-12-23T04:16:00Z"}',
      );
      expect(updated, isNotNull);
      expect(updated!.type, WsEvent.incidentUpdated);
      expect(updated.incidentId, 1042);
      expect(updated.operatorId, 21);
      expect(updated.citizenId, 1021);
      expect(updated.status, 'ARRIVED');

      final location = WsEvent.tryParse(
        '{"type":"OPERATOR_LOCATION","payload":{"operatorUserId":21,"lat":31.2015,"lng":29.9195,"status":"BUSY"},"timestamp":"2026-12-23T04:16:03Z"}',
      );
      expect(location, isNotNull);
      expect(location!.type, WsEvent.operatorLocation);
      expect(location.operatorId, 21);
      expect(location.operatorLatitude, closeTo(31.2015, 0.0001));
      expect(location.operatorLongitude, closeTo(29.9195, 0.0001));
      expect(location.status, 'BUSY');

      final opStatus = WsEvent.tryParse(
        '{"type":"OPERATOR_STATUS","payload":{"operatorUserId":21,"onDuty":true,"status":"AVAILABLE"},"timestamp":"2026-12-23T04:14:00Z"}',
      );
      expect(opStatus, isNotNull);
      expect(opStatus!.type, WsEvent.operatorStatus);
      expect(opStatus.operatorId, 21);
      expect(opStatus.onDuty, isTrue);
      expect(opStatus.status, 'AVAILABLE');
    });

    test('returns null on invalid JSON', () {
      expect(WsEvent.tryParse('not-json'), isNull);
    });
  });

  group('Formatters & Obsidian tokens', () {
    test('formats coordinates, codes, initials, and duration', () {
      expect(Formatters.coords(31.2001, 29.9187), '31.2001°N, 29.9187°E');
      expect(Formatters.incidentCode(42), '#0042');
      expect(Formatters.operatorCode(21), 'OP-21');
      expect(Formatters.initials('Lily Morgan'), 'LM');
      expect(Formatters.mmSs(const Duration(seconds: 94)), '01:34');
      expect(ObsidianColors.severityLabel(4), 'HIGH');
    });
  });
}

extension on AssignedOperatorSummary {
  int get operatorCodeCheck => operatorId;
}
