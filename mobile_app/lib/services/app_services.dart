import 'api_client.dart';
import 'auth_service.dart';
import 'incident_service.dart';
import 'location_service.dart';
import 'operator_service.dart';
import 'token_storage.dart';
import 'ws_client.dart';

/// Lightweight service container shared across Citizen (Student 3)
/// and Operator (Student 4) screens.
class AppServices {
  AppServices._({
    required this.tokenStorage,
    required this.apiClient,
    required this.wsClient,
    required this.authService,
    required this.incidentService,
    required this.operatorService,
    required this.locationService,
  });

  factory AppServices.create() {
    final tokenStorage = TokenStorage();
    final wsClient = WsClient();
    final apiClient = ApiClient(tokenStorage: tokenStorage);
    final authService = AuthService(
      apiClient: apiClient,
      tokenStorage: tokenStorage,
      wsClient: wsClient,
    );
    // Global 401 handler -> clears token, closes WS, returns to AuthScreen.
    apiClient.onUnauthorized = () {
      authService.logout();
    };

    return AppServices._(
      tokenStorage: tokenStorage,
      apiClient: apiClient,
      wsClient: wsClient,
      authService: authService,
      incidentService: IncidentService(apiClient),
      operatorService: OperatorService(apiClient),
      locationService: const LocationService(),
    );
  }

  final TokenStorage tokenStorage;
  final ApiClient apiClient;
  final WsClient wsClient;
  final AuthService authService;
  final IncidentService incidentService;
  final OperatorService operatorService;
  final LocationService locationService;

  Future<void> dispose() async {
    authService.dispose();
    await wsClient.dispose();
  }
}
