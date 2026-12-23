import 'package:intl/intl.dart';

/// Shared formatting helpers for telemetry displays (tabular monospace safe).
class Formatters {
  Formatters._();

  static String coords(double lat, double lon) {
    final ns = lat >= 0 ? 'N' : 'S';
    final ew = lon >= 0 ? 'E' : 'W';
    return '${lat.abs().toStringAsFixed(4)}°$ns, ${lon.abs().toStringAsFixed(4)}°$ew';
  }

  /// Formats a duration as `MM:SS` (e.g. `00:34`, `04:12`).
  static String mmSs(Duration duration) {
    final totalSeconds = duration.inSeconds.clamp(0, 359999);
    final minutes = (totalSeconds ~/ 60).toString().padLeft(2, '0');
    final seconds = (totalSeconds % 60).toString().padLeft(2, '0');
    return '$minutes:$seconds';
  }

  static String distanceMeters(double meters) {
    if (meters < 1000) {
      return '${meters.round()}m';
    }
    return '${(meters / 1000).toStringAsFixed(2)}km';
  }

  static String incidentCode(int id) => '#${id.toString().padLeft(4, '0')}';

  static String operatorCode(int id) => 'OP-${id.toString().padLeft(2, '0')}';

  static String shortDate(DateTime date) => DateFormat('dd MMM').format(date);

  static String initials(String fullName) {
    final parts = fullName
        .trim()
        .split(RegExp(r'\s+'))
        .where((p) => p.isNotEmpty)
        .toList();
    if (parts.isEmpty) return 'OP';
    if (parts.length == 1) {
      final single = parts.first.toUpperCase();
      return single.length >= 2 ? single.substring(0, 2) : single;
    }
    return '${parts.first[0]}${parts.last[0]}'.toUpperCase();
  }

  static DateTime? parseDateTime(dynamic value) {
    if (value == null) return null;
    if (value is String && value.isNotEmpty) {
      return DateTime.tryParse(value)?.toLocal();
    }
    return null;
  }
}
