import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:latlong2/latlong.dart' hide Path;

import '../theme/obsidian_theme.dart';

/// Incident Dot Marker matching Penpot `04 — Map & Geospatial Patterns`.
///
/// - PENDING: ringed hollow-halo thermal dot
/// - ASSIGNED / ARRIVED: solid thermal dot with crisp outer halo
class IncidentPinMarker extends StatelessWidget {
  const IncidentPinMarker({
    super.key,
    required this.severity,
    this.isPending = true,
    this.size = 44,
  });

  final int severity;
  final bool isPending;
  final double size;

  @override
  Widget build(BuildContext context) {
    final ringColor = ObsidianColors.severityColor(severity);
    final fillColor = severity == 5 && !isPending
        ? ObsidianColors.incidentS5Fill
        : ringColor;

    return SizedBox(
      width: size,
      height: size,
      child: Stack(
        alignment: Alignment.center,
        children: [
          Container(
            width: size,
            height: size,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              color: ringColor.withValues(alpha: 0.14),
              border: Border.all(
                color: ringColor,
                width: isPending ? 1.8 : 1.4,
              ),
            ),
          ),
          Container(
            width: size * 0.30,
            height: size * 0.30,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              color: fillColor,
            ),
          ),
        ],
      ),
    );
  }
}

/// Directional chevron marker for Operators (Cool Telemetry: Steel Blue / Sage).
/// Zero hue overlap with warm incident dots!
class OperatorChevronMarker extends StatelessWidget {
  const OperatorChevronMarker({
    super.key,
    required this.color,
    this.label,
    this.headingRadians = 0,
  });

  final Color color;
  final String? label;
  final double headingRadians;

  @override
  Widget build(BuildContext context) {
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        if (label != null) ...[
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
            decoration: BoxDecoration(
              color: ObsidianColors.bgCanvas.withValues(alpha: 0.92),
              borderRadius: BorderRadius.circular(ObsidianRadii.sm),
              border: Border.all(color: color, width: 1),
            ),
            child: Text(
              label!,
              maxLines: 1,
              softWrap: false,
              overflow: TextOverflow.visible,
              style: ObsidianText.timestamp(color: color)
                  .copyWith(fontSize: 10, fontWeight: FontWeight.w600),
            ),
          ),
          const SizedBox(height: 6),
        ],
        Transform.rotate(
          angle: headingRadians,
          child: CustomPaint(
            size: const Size(20, 20),
            painter: _ChevronPainter(color: color),
          ),
        ),
      ],
    );
  }
}

class _ChevronPainter extends CustomPainter {
  const _ChevronPainter({required this.color});

  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final w = size.width;
    final h = size.height;
    final path = Path()
      ..moveTo(w * 0.5, 0)
      ..lineTo(w, h)
      ..lineTo(w * 0.5, h * 0.72)
      ..lineTo(0, h)
      ..close();

    final fillPaint = Paint()
      ..color = color
      ..style = PaintingStyle.fill;
    final strokePaint = Paint()
      ..color = ObsidianColors.bgCanvas
      ..strokeWidth = 1.6
      ..style = PaintingStyle.stroke;

    canvas.drawPath(path, fillPaint);
    canvas.drawPath(path, strokePaint);
  }

  @override
  bool shouldRepaint(covariant _ChevronPainter oldDelegate) =>
      oldDelegate.color != color;
}

/// Builds the cased Steel Blue street-route polyline layer matching Penpot page 04.
PolylineLayer buildCasedRouteLayer(List<LatLng> points) {
  return PolylineLayer(
    polylines: [
      Polyline(
        points: points,
        strokeWidth: 7,
        color: ObsidianColors.operatorRouteCase,
        strokeCap: StrokeCap.round,
        strokeJoin: StrokeJoin.round,
      ),
      Polyline(
        points: points,
        strokeWidth: 3.5,
        color: ObsidianColors.operatorBusy,
        strokeCap: StrokeCap.round,
        strokeJoin: StrokeJoin.round,
      ),
    ],
  );
}

/// Computes compass bearing in radians between two coordinates so the operator
/// chevron points toward the incident.
double bearingRadians(LatLng from, LatLng to) {
  final lat1 = from.latitude * math.pi / 180.0;
  final lat2 = to.latitude * math.pi / 180.0;
  final dLon = (to.longitude - from.longitude) * math.pi / 180.0;
  final y = math.sin(dLon) * math.cos(lat2);
  final x = math.cos(lat1) * math.sin(lat2) -
      math.sin(lat1) * math.cos(lat2) * math.cos(dLon);
  return math.atan2(y, x);
}

/// Creates a lightweight clean L-shaped city route approximation when no OSRM
/// geometry is available yet, matching Penpot's orthogonal Alexandria grid look.
List<LatLng> orthogonalRoute(LatLng from, LatLng to) {
  final corner = LatLng(from.latitude, to.longitude);
  return [from, corner, to];
}
