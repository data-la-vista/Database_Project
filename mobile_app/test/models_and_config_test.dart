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
