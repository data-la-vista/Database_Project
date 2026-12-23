import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:latlong2/latlong.dart';

import '../../config/app_config.dart';
import '../../models/incident_models.dart';
import '../../models/ws_event.dart';
import '../../services/app_services.dart';
import '../../services/ws_client.dart';
import '../../services/route_service.dart';
import '../../theme/obsidian_theme.dart';
import '../../utils/formatters.dart';
import '../../widgets/map_markers.dart';
import '../../widgets/obsidian_widgets.dart';
import 'my_reports_screen.dart';

/// Mirror of Penpot `07 — Citizen Mobile` -> `Citizen / Tracker / Live Mission`.
///
/// Updates live via `WsClient.onEvent` AND automatically polls
/// `GET /api/incidents/{id}` every [AppConfig.trackerPollInterval] when WS is
/// disconnected, so it works out of the box against Phase 1 REST backend too.
class LiveTrackerScreen extends StatefulWidget {
  const LiveTrackerScreen({
    super.key,
    required this.services,
    required this.initialIncident,
  });

  final AppServices services;
  final IncidentRecord initialIncident;

  @override
  State<LiveTrackerScreen> createState() => _LiveTrackerScreenState();
}

class _LiveTrackerScreenState extends State<LiveTrackerScreen> {
  final MapController _mapController = MapController();
  final Distance _distance = const Distance();

  late IncidentRecord _incident;
  Timer? _tickTimer;
  Timer? _pollTimer;
  StreamSubscription<WsEvent>? _wsSub;
  DateTime? _lastWsLocationAt;
  bool _hasFittedBounds = false;
  int _pollTicks = 0;
  final RouteService _routeService = RouteService();
  List<LatLng> _route = const [];
  LatLng? _routedFrom;
  DateTime _routedAt = DateTime(2000);

  @override
  void initState() {
    super.initState();
    _incident = widget.initialIncident;
    _subscribeWs();
    widget.services.wsClient.connectionState.addListener(_onWsState);
    _startTimers();
    // Refresh once immediately in case assignment landed right after POST return.
    _refreshFromRest();
  }

  @override
  void dispose() {
    widget.services.wsClient.connectionState.removeListener(_onWsState);
    _wsSub?.cancel();
    _tickTimer?.cancel();
    _pollTimer?.cancel();
    super.dispose();
  }

  // Events sent while disconnected are lost, so re-read on every (re)connect.
  void _onWsState() {
    if (widget.services.wsClient.connectionState.value ==
        WsConnectionState.connected) {
      _refreshFromRest();
    }
  }

  void _subscribeWs() {
    _wsSub = widget.services.wsClient.onEvent.listen((event) {
      if (!mounted) return;
      final sameIncident = event.incidentId == _incident.incidentId;
      final sameOperator = _incident.assignment != null &&
          event.operatorId == _incident.assignment!.operatorId;

      if (event.type == WsEvent.operatorLocation &&
          sameOperator &&
          _incident.isActive) {
        final lat = event.operatorLatitude;
        final lon = event.operatorLongitude;
        if (lat != null && lon != null && _incident.assignment != null) {
          _lastWsLocationAt = DateTime.now();
          final current = _incident.assignment!;
          setState(() {
            _incident = _incident.copyWith(
              assignment: AssignedOperatorSummary(
                assignmentId: current.assignmentId,
                operatorId: current.operatorId,
                operatorName: current.operatorName,
                operatorStatus: event.status ?? current.operatorStatus,
                operatorLatitude: lat,
                operatorLongitude: lon,
                assignedAt: current.assignedAt,
                arrivedAt: current.arrivedAt,
                resolvedAt: current.resolvedAt,
              ),
            );
          });
        }
        _updateRoute();
        return;
      }

      if (sameIncident &&
          (event.isAssignmentEvent ||
              event.type == WsEvent.incidentUpdated ||
              event.type == WsEvent.assignmentCleared)) {
        _refreshFromRest();
      }
    });
  }

  void _startTimers() {
    // 1-second UI timer for live elapsed / reported-ago counters.
    _tickTimer = Timer.periodic(const Duration(seconds: 1), (_) {
      if (mounted && _incident.isActive) {
        setState(() {});
      }
    });

    // Poll every interval when WS is disconnected or when an assigned operator
    // isn't receiving live WS location pushes yet (Student 1 currently sends
    // OPERATOR_LOCATION to admins only). Back off to every 5th tick once live
    // WS location updates arrive (or while PENDING, since assignment changes push).
    _pollTimer = Timer.periodic(AppConfig.trackerPollInterval, (_) {
      if (!mounted || !_incident.isActive) return;
      _pollTicks++;
      final wsConnected = widget.services.wsClient.connectionState.value ==
          WsConnectionState.connected;
      final hasRecentWsLocation = _lastWsLocationAt != null &&
          DateTime.now().difference(_lastWsLocationAt!).inSeconds < 10;
      final needsLocationPoll =
          _incident.assignment != null && !hasRecentWsLocation;
      if (!wsConnected || needsLocationPoll || _pollTicks % 5 == 0) {
        _refreshFromRest();
      }
    });
  }

  Future<void> _refreshFromRest() async {
    try {
      final latest = await widget.services.incidentService
          .getIncidentById(_incident.incidentId);
      if (!mounted) return;
      final assignmentChanged =
          latest.assignment?.location != _incident.assignment?.location ||
              latest.status != _incident.status;
      setState(() => _incident = latest);
      _updateRoute();
      if (assignmentChanged && !_hasFittedBounds) {
        _fitCameraToMission();
      }
    } catch (_) {
      // Transient polling errors shouldn't disrupt the live view.
    }
  }

  Future<void> _updateRoute() async {
    final from = _incident.assignment?.location;
    if (from == null || !_incident.isActive) return;

    // Stay within the demo server's limits.
    if (DateTime.now().difference(_routedAt).inSeconds < 5) return;
    if (_routedFrom != null &&
        _distance.as(LengthUnit.Meter, _routedFrom!, from) < 30) {
      return;
    }
    _routedAt = DateTime.now();

    final points = await _routeService.fetch(from, _incident.location);
    if (!mounted || points == null) return;
    setState(() {
      _route = points;
      _routedFrom = from;
    });
  }

  void _fitCameraToMission() {
    final opLocation = _incident.assignment?.location;
    if (opLocation == null) return;
    try {
      final bounds = LatLngBounds.fromPoints([_incident.location, opLocation]);
      _mapController.fitCamera(
        CameraFit.bounds(
          bounds: bounds,
          padding: const EdgeInsets.fromLTRB(56, 110, 56, 56),
          maxZoom: 16.5,
        ),
      );
      _hasFittedBounds = true;
    } catch (_) {
      // Map may not be laid out yet on first frame.
    }
  }

  String _headlineForStatus(IncidentStatus status) {
    switch (status) {
      case IncidentStatus.pending:
        return 'Finding Nearest Unit…';
      case IncidentStatus.assigned:
        return 'Unit Assigned — On the Way';
      case IncidentStatus.arrived:
        return 'Unit Arrived — On Scene';
      case IncidentStatus.resolved:
        return 'Incident Resolved';
    }
  }

  Duration _elapsedDuration() {
    final start = _incident.createdAt ?? DateTime.now();
    final end = _incident.status == IncidentStatus.resolved
        ? (_incident.assignment?.resolvedAt ??
        _incident.assignment?.arrivedAt ??
        DateTime.now())
        : DateTime.now();
    final diff = end.difference(start);
    return diff.isNegative ? Duration.zero : diff;
  }

  @override
  Widget build(BuildContext context) {
    final assignment = _incident.assignment;
    final opLocation = _incident.isActive ? assignment?.location : null;
    final incLocation = _incident.location;
    double? distanceMeters;
    if (opLocation != null) {
      distanceMeters = _distance.as(LengthUnit.Meter, opLocation, incLocation);
    }

    final routePoints =
    (opLocation != null && _incident.status != IncidentStatus.resolved)
        ? (_route.isNotEmpty ? _route : orthogonalRoute(opLocation, incLocation))
        : const <LatLng>[];

    final severityLabel = ObsidianColors.severityLabel(_incident.severity);
    final elapsed = _elapsedDuration();

    return Scaffold(
      backgroundColor: ObsidianColors.bgCanvas,
      body: Column(
        children: [
          Expanded(
            child: Stack(
              children: [
                FlutterMap(
                  mapController: _mapController,
                  options: MapOptions(
                    initialCenter: incLocation,
                    initialZoom: 15.2,
                    minZoom: 4,
                    maxZoom: 19,
                    backgroundColor: ObsidianColors.mapLand,
                    onMapReady: () {
                      if (opLocation != null && !_hasFittedBounds) {
                        _fitCameraToMission();
                      }
                    },
                  ),
                  children: [
                    TileLayer(
                      urlTemplate: AppConfig.mapTileUrl,
                      userAgentPackageName: AppConfig.mapUserAgent,
                    ),
                    if (routePoints.isNotEmpty)
                      buildCasedRouteLayer(routePoints),
                    MarkerLayer(
                      markers: [
                        Marker(
                          point: incLocation,
                          width: 48,
                          height: 48,
                          child: IncidentPinMarker(
                            severity: _incident.severity,
                            isPending:
                            _incident.status == IncidentStatus.pending,
                            size: 46,
                          ),
                        ),
                        if (opLocation != null)
                          Marker(
                            point: opLocation,
                            width: 140,
                            height: 62,
                            alignment: Alignment.topCenter,
                            child: OperatorChevronMarker(
                              color: ObsidianColors.operatorBusy,
                              headingRadians:
                              bearingRadians(opLocation, incLocation),
                              label: assignment != null
                                  ? '${Formatters.operatorCode(assignment.operatorId)}'
                                  '${distanceMeters != null ? ' • ${Formatters.distanceMeters(distanceMeters)}' : ''}'
                                  : null,
                            ),
                          ),
                      ],
                    ),
                    const RichAttributionWidget(
                      attributions: [
                        TextSourceAttribution('© OpenStreetMap / CARTO'),
                      ],
                    ),
                  ],
                ),

                // Top Floating Incident Status Bar
                SafeArea(
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(16, 10, 16, 0),
                    child: ValueListenableBuilder<WsConnectionState>(
                      valueListenable: widget.services.wsClient.connectionState,
                      builder: (context, wsState, _) {
                        final isWsLive = wsState == WsConnectionState.connected;
                        final dotColor = _incident.status ==
                            IncidentStatus.resolved
                            ? ObsidianColors.operatorAvailable
                            : (isWsLive
                            ? ObsidianColors.operatorAvailable
                            : ObsidianColors.operatorStale);
                        final modeLabel = _incident.status ==
                            IncidentStatus.resolved
                            ? 'CLOSED'
                            : (isWsLive ? 'LIVE' : 'SYNC');

                        return Container(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 12,
                            vertical: 10,
                          ),
                          decoration: BoxDecoration(
                            color: ObsidianColors.bgSurface.withValues(alpha: 0.95),
                            borderRadius:
                            BorderRadius.circular(ObsidianRadii.lg),
                            border: Border.all(
                              color: ObsidianColors.borderSubtle,
                            ),
                          ),
                          child: Row(
                            children: [
                              Container(
                                width: 8,
                                height: 8,
                                decoration: BoxDecoration(
                                  shape: BoxShape.circle,
                                  color: dotColor,
                                ),
                              ),
                              const SizedBox(width: 10),
                              Expanded(
                                child: Column(
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  mainAxisSize: MainAxisSize.min,
                                  children: [
                                    Text(
                                      'INCIDENT ${Formatters.incidentCode(_incident.incidentId)}  •  $modeLabel',
                                      style: ObsidianText.id(),
                                    ),
                                    const SizedBox(height: 2),
                                    Text(
                                      'Reported ${Formatters.mmSs(elapsed)} ago',
                                      style: ObsidianText.timestamp(),
                                    ),
                                  ],
                                ),
                              ),
                              Material(
                                color: ObsidianColors.bgElevated,
                                shape: RoundedRectangleBorder(
                                  borderRadius:
                                  BorderRadius.circular(ObsidianRadii.sm),
                                  side: const BorderSide(
                                    color: ObsidianColors.borderSubtle,
                                  ),
                                ),
                                child: InkWell(
                                  onTap: () {
                                    Navigator.of(context).pushReplacement(
                                      MaterialPageRoute<void>(
                                        builder: (_) => MyReportsScreen(
                                          services: widget.services,
                                        ),
                                      ),
                                    );
                                  },
                                  borderRadius:
                                  BorderRadius.circular(ObsidianRadii.sm),
                                  child: Padding(
                                    padding: const EdgeInsets.symmetric(
                                      horizontal: 12,
                                      vertical: 7,
                                    ),
                                    child: Text(
                                      'My Reports',
                                      style: ObsidianText.secondary(
                                        color: ObsidianColors.inkPrimary,
                                      ).copyWith(
                                        fontSize: 11,
                                        fontWeight: FontWeight.w600,
                                      ),
                                    ),
                                  ),
                                ),
                              ),
                            ],
                          ),
                        );
                      },
                    ),
                  ),
                ),

                // Fit camera button when operator location is present
                if (opLocation != null)
                  Positioned(
                    right: 16,
                    bottom: 14,
                    child: Material(
                      color: ObsidianColors.bgSurface.withValues(alpha: 0.94),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(ObsidianRadii.md),
                        side: const BorderSide(
                          color: ObsidianColors.borderSubtle,
                        ),
                      ),
                      child: InkWell(
                        onTap: _fitCameraToMission,
                        borderRadius: BorderRadius.circular(ObsidianRadii.md),
                        child: const SizedBox(
                          width: 40,
                          height: 40,
                          child: Icon(
                            Icons.center_focus_strong,
                            size: 18,
                            color: ObsidianColors.inkPrimary,
                          ),
                        ),
                      ),
                    ),
                  ),
              ],
            ),
          ),

          // Bottom Live Mission Sheet (matches Penpot 07)
          Container(
            width: double.infinity,
            constraints: BoxConstraints(
              maxHeight: MediaQuery.sizeOf(context).height * 0.6,
            ),
            decoration: const BoxDecoration(
              color: ObsidianColors.bgSurface,
              border: Border(
                top: BorderSide(color: ObsidianColors.borderSubtle),
              ),
            ),
            child: SafeArea(
              top: false,
              child: SingleChildScrollView(
                padding: const EdgeInsets.fromLTRB(20, 20, 20, 16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Row(
                      children: [
                        Expanded(
                          child: Text(
                            _headlineForStatus(_incident.status),
                            style: ObsidianText.screenTitle().copyWith(
                              fontSize: 18,
                            ),
                          ),
                        ),
                        const SizedBox(width: 8),
                        Text(
                          Formatters.mmSs(elapsed),
                          style: ObsidianText.kpi(
                            color: _incident.status == IncidentStatus.resolved
                                ? ObsidianColors.operatorAvailable
                                : ObsidianColors.operatorBusy,
                          ).copyWith(fontSize: 16),
                        ),
                      ],
                    ),
                    const SizedBox(height: 20),

                    LifecycleStepper(status: _incident.status),
                    const SizedBox(height: 20),
                    const Divider(color: ObsidianColors.borderSubtle, height: 1),
                    const SizedBox(height: 16),

                    // Assigned operator strip
                    if (assignment != null)
                      Row(
                        children: [
                          Container(
                            width: 44,
                            height: 44,
                            decoration: BoxDecoration(
                              color: ObsidianColors.bgElevated,
                              borderRadius:
                              BorderRadius.circular(ObsidianRadii.md),
                              border: Border.all(
                                color: ObsidianColors.borderStrong,
                              ),
                            ),
                            child: Center(
                              child: Text(
                                Formatters.initials(assignment.operatorName),
                                style: ObsidianText.id().copyWith(fontSize: 13),
                              ),
                            ),
                          ),
                          const SizedBox(width: 14),
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  assignment.operatorName,
                                  style: ObsidianText.panelTitle(),
                                ),
                                const SizedBox(height: 3),
                                Text(
                                  'RESPONSE UNIT ${Formatters.operatorCode(assignment.operatorId)}'
                                      '  •  ${_incident.status == IncidentStatus.arrived ? 'ON SCENE' : (_incident.status == IncidentStatus.resolved ? 'COMPLETED' : 'EN ROUTE')}',
                                  style: ObsidianText.timestamp(
                                    color: _incident.status ==
                                        IncidentStatus.resolved
                                        ? ObsidianColors.operatorAvailable
                                        : ObsidianColors.operatorBusy,
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ],
                      )
                    else
                      Row(
                        children: [
                          Container(
                            width: 44,
                            height: 44,
                            decoration: BoxDecoration(
                              color: ObsidianColors.bgElevated,
                              borderRadius:
                              BorderRadius.circular(ObsidianRadii.md),
                              border: Border.all(
                                color: ObsidianColors.borderSubtle,
                              ),
                            ),
                            child: const Center(
                              child: SizedBox(
                                width: 16,
                                height: 16,
                                child: CircularProgressIndicator(
                                  strokeWidth: 2,
                                  color: ObsidianColors.operatorStale,
                                ),
                              ),
                            ),
                          ),
                          const SizedBox(width: 14),
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  'Awaiting Available Unit',
                                  style: ObsidianText.panelTitle(),
                                ),
                                const SizedBox(height: 3),
                                Text(
                                  'AUTO-DISPATCH QUEUE  •  PRIORITY ${(_incident.effectivePriority).toStringAsFixed(1)}',
                                  style: ObsidianText.timestamp(
                                    color: ObsidianColors.operatorStale,
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ],
                      ),

                    const SizedBox(height: 16),
                    const Divider(color: ObsidianColors.borderSubtle, height: 1),
                    const SizedBox(height: 14),

                    Row(
                      children: [
                        SeverityDot(severity: _incident.severity),
                        const SizedBox(width: 8),
                        Text(
                          'S${_incident.severity} $severityLabel  •  '
                              '${Formatters.coords(_incident.latitude, _incident.longitude)}',
                          style: ObsidianText.timestamp(
                            color: ObsidianColors.inkSecondary,
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 8),
                    Text(
                      _incident.description,
                      maxLines: 3,
                      overflow: TextOverflow.ellipsis,
                      style: ObsidianText.secondary(
                        color: ObsidianColors.inkSecondary,
                      ),
                    ),

                    const SizedBox(height: 20),
                    ObsidianSecondaryButton(
                      label: 'Report Another Emergency',
                      onPressed: () {
                        Navigator.of(context).popUntil((r) => r.isFirst);
                      },
                    ),
                  ],
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}
