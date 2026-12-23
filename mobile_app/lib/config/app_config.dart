import 'package:latlong2/latlong.dart';

/// Central configuration for the Rapid Response Dispatch mobile app.
///
/// Override at build/run time without editing source files:
///   flutter run --dart-define=API_BASE_URL=http://192.168.1.42:8080 \
///               --dart-define=WS_URL=ws://192.168.1.42:8080/ws \
///               --dart-define=USE_MOCK_WS=false
class AppConfig {
  AppConfig._();

  /// Base URL of the Spring Boot REST API (Android-only).
  /// - Android emulator -> http://10.0.2.2:8080
  /// - Physical phone   -> http://<YOUR_LAPTOP_LAN_IP>:8080
  static const String apiBaseUrl = String.fromEnvironment(
    'API_BASE_URL',
    defaultValue: 'http://10.0.2.2:8080',
  );

  /// WebSocket endpoint (agree final path/query with Student 1).
  /// Token is appended as `?token=<JWT>` by [WsClient].
  /// Derived from [apiBaseUrl] unless `WS_URL` is given.
  static const String _wsOverride = String.fromEnvironment('WS_URL');

  static String get wsUrl => _wsOverride.isNotEmpty
      ? _wsOverride
      : '${apiBaseUrl.replaceFirst('http', 'ws')}/ws';

  /// When true, [WsClient] won't fail if the server WS isn't live yet and
  /// Citizen Live Tracker falls back cleanly to REST polling.
  static const bool useMockWs = bool.fromEnvironment(
    'USE_MOCK_WS',
    defaultValue: false,
  );

  /// Fallback polling interval for Citizen Live Tracker when WS is disconnected.
  static const Duration trackerPollInterval = Duration(seconds: 4);

  /// Auto-reconnect delay for [WsClient].
  static const Duration wsReconnectDelay = Duration(seconds: 3);

  /// HTTP timeouts.
  static const Duration connectTimeout = Duration(seconds: 10);
  static const Duration receiveTimeout = Duration(seconds: 12);

  /// Default map center — Alexandria (Stanley Bridge / Corniche area, 2x2 km sim).
  /// Matches Penpot prototype (`31.2001°N, 29.9187°E`).
  static const LatLng defaultCenter = LatLng(31.2001, 29.9187);
  static const double defaultZoom = 15.0;

  /// Map tiles:
  /// Default uses CartoDB Dark Matter (matches Penpot page 04: "OSM DARK MATTER").
  /// Switch to standard OSM tiles with `--dart-define=USE_STANDARD_OSM=true`.
  static const bool useStandardOsm = bool.fromEnvironment(
    'USE_STANDARD_OSM',
    defaultValue: true,
  );

  static const String darkMatterTileUrl =
      'https://basemaps.cartocdn.com/dark_all/{z}/{x}/{y}.png';
  static const String standardOsmTileUrl =
      'https://tile.openstreetmap.org/{z}/{x}/{y}.png';

  static String get mapTileUrl =>
      useStandardOsm ? standardOsmTileUrl : darkMatterTileUrl;

  /// User-Agent required by OpenStreetMap tile usage policy.
  static const String mapUserAgent = 'AlexU-RapidDispatch-Mobile/1.0';
}
