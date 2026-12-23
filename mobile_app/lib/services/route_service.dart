import 'package:dio/dio.dart';
import 'package:latlong2/latlong.dart';

/// Street routes from the public OSRM demo server.
class RouteService {
  final Dio _dio = Dio(BaseOptions(
    connectTimeout: const Duration(seconds: 5),
    receiveTimeout: const Duration(seconds: 5),
  ));

  /// Returns the route's points, or null if routing failed.
  Future<List<LatLng>?> fetch(LatLng from, LatLng to) async {
    try {
      final response = await _dio.get<Map<String, dynamic>>(
        'https://router.project-osrm.org/route/v1/driving/'
            '${from.longitude},${from.latitude};${to.longitude},${to.latitude}',
        queryParameters: {'overview': 'full', 'geometries': 'geojson'},
      );
      final coords =
      response.data!['routes'][0]['geometry']['coordinates'] as List;
      return [
        for (final c in coords)
          LatLng((c[1] as num).toDouble(), (c[0] as num).toDouble()),
      ];
    } catch (_) {
      return null;
    }
  }
}