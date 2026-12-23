import 'package:geolocator/geolocator.dart';
import 'package:latlong2/latlong.dart';

class LocationResult {
  const LocationResult({
    required this.point,
    required this.isLiveGps,
    this.errorMessage,
    this.permissionDeniedForever = false,
  });

  final LatLng point;
  final bool isLiveGps;
  final String? errorMessage;
  final bool permissionDeniedForever;
}

/// Runtime GPS permission + single-fix helper shared by Citizen & Operator.
class LocationService {
  const LocationService();

  /// Requests location permission if needed and returns the device's GPS fix.
  /// Never throws — returns a [LocationResult] with actionable error info
  /// so the UI can show a clean retry banner and still let citizens drag the map pin.
  Future<LocationResult> getCurrentLocation({required LatLng fallback}) async {
    try {
      final serviceEnabled = await Geolocator.isLocationServiceEnabled();
      if (!serviceEnabled) {
        return LocationResult(
          point: fallback,
          isLiveGps: false,
          errorMessage: 'GPS is turned off. Enable location or drag the map pin.',
        );
      }

      var permission = await Geolocator.checkPermission();
      if (permission == LocationPermission.denied) {
        permission = await Geolocator.requestPermission();
      }

      if (permission == LocationPermission.denied) {
        return LocationResult(
          point: fallback,
          isLiveGps: false,
          errorMessage:
              'Location permission denied. Tap Retry or adjust the map pin manually.',
        );
      }

      if (permission == LocationPermission.deniedForever) {
        return LocationResult(
          point: fallback,
          isLiveGps: false,
          permissionDeniedForever: true,
          errorMessage:
              'Location access permanently denied. Enable in Settings or drag the map pin.',
        );
      }

      final position = await Geolocator.getCurrentPosition(
        locationSettings: const LocationSettings(
          accuracy: LocationAccuracy.high,
          timeLimit: Duration(seconds: 8),
        ),
      );

      return LocationResult(
        point: LatLng(position.latitude, position.longitude),
        isLiveGps: true,
      );
    } catch (_) {
      return LocationResult(
        point: fallback,
        isLiveGps: false,
        errorMessage: 'Could not acquire GPS fix. Using Alexandria center — drag pin to adjust.',
      );
    }
  }

  /// Opens OS app settings when permission was permanently denied.
  Future<bool> openAppSettings() => Geolocator.openAppSettings();
}
