import '../models/incident_models.dart';
import 'api_client.dart';

/// Citizen REST operations backed by `IncidentController.java`.
class IncidentService {
  const IncidentService(this._apiClient);

  final ApiClient _apiClient;

  /// `POST /api/incidents` — creates incident and triggers immediate server assignment.
  Future<IncidentRecord> reportIncident(CreateIncidentPayload payload) async {
    final response = await _apiClient.post(
      '/api/incidents',
      data: payload.toJson(),
    );
    return IncidentRecord.fromJson(
      Map<String, dynamic>.from(response.data as Map),
    );
  }

  /// `GET /api/incidents/mine` — lists all incidents reported by the signed-in citizen.
  Future<List<IncidentRecord>> getMyIncidents() async {
    final response = await _apiClient.get('/api/incidents/mine');
    final list = response.data;
    if (list is! List) return const [];
    return list
        .whereType<Map>()
        .map((e) => IncidentRecord.fromJson(Map<String, dynamic>.from(e)))
        .toList();
  }

  /// `GET /api/incidents/{id}` — fetches latest status & assigned operator location.
  Future<IncidentRecord> getIncidentById(int incidentId) async {
    final response = await _apiClient.get('/api/incidents/$incidentId');
    return IncidentRecord.fromJson(
      Map<String, dynamic>.from(response.data as Map),
    );
  }
}
