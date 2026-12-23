import '../models/operator_models.dart';
import 'api_client.dart';

/// Operator REST operations backed by `OperatorController.java`.
///
/// Built by Student 3 as shared plumbing so Student 4 only needs to build
/// the Operator screens in `lib/screens/operator/` and wire them here.
class OperatorService {
  const OperatorService(this._apiClient);

  final ApiClient _apiClient;

  /// `POST /api/operators/duty/on`
  Future<DutyStatusResponse> goOnDuty({
    double? latitude,
    double? longitude,
  }) async {
    final body = (latitude != null && longitude != null)
        ? {'latitude': latitude, 'longitude': longitude}
        : null;
    final response = await _apiClient.post('/api/operators/duty/on', data: body);
    return DutyStatusResponse.fromJson(
      Map<String, dynamic>.from(response.data as Map),
    );
  }

  /// `POST /api/operators/duty/off` (returns HTTP 409 if on an active mission).
  Future<DutyStatusResponse> goOffDuty() async {
    final response = await _apiClient.post('/api/operators/duty/off');
    return DutyStatusResponse.fromJson(
      Map<String, dynamic>.from(response.data as Map),
    );
  }

  /// `POST /api/operators/location` (high-frequency GPS ping every 2–3s).
  Future<LocationUpdateResponse> updateLocation({
    required double latitude,
    required double longitude,
  }) async {
    final response = await _apiClient.post(
      '/api/operators/location',
      data: {'latitude': latitude, 'longitude': longitude},
    );
    return LocationUpdateResponse.fromJson(
      Map<String, dynamic>.from(response.data as Map),
    );
  }

  /// `GET /api/operators/me/assignment`
  Future<ActiveAssignmentResponse?> getMyAssignment() async {
    try {
      final response = await _apiClient.get('/api/operators/me/assignment');
      if (response.data == null || response.data == '') return null;
      return ActiveAssignmentResponse.fromJson(
        Map<String, dynamic>.from(response.data as Map),
      );
    } on ApiException catch (e) {
      // The server answers 404 when the operator has no active mission.
      if (e.statusCode == 404) return null;
      rethrow;
    }
  }

  /// `POST /api/assignments/{id}/arrive`
  Future<AssignmentActionResponse> markArrived(int assignmentId) async {
    final response = await _apiClient.post(
      '/api/assignments/$assignmentId/arrive',
    );
    return AssignmentActionResponse.fromJson(
      Map<String, dynamic>.from(response.data as Map),
    );
  }

  /// `POST /api/assignments/{id}/resolve`
  Future<AssignmentActionResponse> markResolved(int assignmentId) async {
    final response = await _apiClient.post(
      '/api/assignments/$assignmentId/resolve',
    );
    return AssignmentActionResponse.fromJson(
      Map<String, dynamic>.from(response.data as Map),
    );
  }
}
