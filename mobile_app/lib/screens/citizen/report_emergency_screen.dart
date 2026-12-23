import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:latlong2/latlong.dart';

import '../../config/app_config.dart';
import '../../models/incident_models.dart';
import '../../services/api_client.dart';
import '../../services/app_services.dart';
import '../../theme/obsidian_theme.dart';
import '../../utils/formatters.dart';
import '../../widgets/map_markers.dart';
import '../../widgets/obsidian_widgets.dart';
import 'live_tracker_screen.dart';
import 'my_reports_screen.dart';

/// Mirror of Penpot `07 — Citizen Mobile` -> `Citizen / Report / Emergency`.
///
/// Features:
/// - Fullscreen OSM Dark Matter map (`flutter_map`) with draggable pin adjustment
/// - Live device GPS capture via `geolocator` + retry / settings prompt if denied
/// - 1–5 thermal Severity Picker
/// - 255-char description field with live counter
/// - Submits `POST /api/incidents` and transitions straight to `LiveTrackerScreen`
class ReportEmergencyScreen extends StatefulWidget {
  const ReportEmergencyScreen({
    super.key,
    required this.services,
  });

  final AppServices services;

  @override
  State<ReportEmergencyScreen> createState() => _ReportEmergencyScreenState();
}

class _ReportEmergencyScreenState extends State<ReportEmergencyScreen> {
  final MapController _mapController = MapController();
  final TextEditingController _descriptionController = TextEditingController();

  LatLng _selectedPoint = AppConfig.defaultCenter;
  int _severity = 4; // Matches Penpot S4 High default highlight
  int _myReportsCount = 0;

  bool _isAcquiringGps = false;
  bool _hasLiveGps = false;
  bool _permissionDeniedForever = false;
  String? _gpsBannerMessage;

  bool _isSubmitting = false;
  String? _submitError;

  @override
  void initState() {
    super.initState();
    _descriptionController.addListener(() {
      if (mounted) setState(() {});
    });
    _acquireGps(moveCamera: true);
    _refreshReportsCount();
  }

  @override
  void dispose() {
    _descriptionController.dispose();
    super.dispose();
  }

  Future<void> _acquireGps({required bool moveCamera}) async {
    setState(() {
      _isAcquiringGps = true;
      _gpsBannerMessage = null;
    });

    final result = await widget.services.locationService.getCurrentLocation(
      fallback: _selectedPoint,
    );

    if (!mounted) return;
    setState(() {
      _isAcquiringGps = false;
      _hasLiveGps = result.isLiveGps;
      _permissionDeniedForever = result.permissionDeniedForever;
      _gpsBannerMessage = result.errorMessage;
      if (result.isLiveGps) {
        _selectedPoint = result.point;
      }
    });

    if (moveCamera && result.isLiveGps) {
      _mapController.move(result.point, AppConfig.defaultZoom);
    }
  }

  Future<void> _refreshReportsCount() async {
    try {
      final list = await widget.services.incidentService.getMyIncidents();
      if (!mounted) return;
      setState(() => _myReportsCount = list.length);
    } catch (_) {
      // Non-critical badge count; silently leave current count.
    }
  }

  Future<void> _submitIncident() async {
    final desc = _descriptionController.text.trim();
    if (desc.isEmpty) {
      setState(() {
        _submitError = 'Please enter a short description of the emergency.';
      });
      return;
    }

    setState(() {
      _isSubmitting = true;
      _submitError = null;
    });

    try {
      final created = await widget.services.incidentService.reportIncident(
        CreateIncidentPayload(
          latitude: _selectedPoint.latitude,
          longitude: _selectedPoint.longitude,
          severity: _severity,
          description: desc,
        ),
      );
      if (!mounted) return;
      _descriptionController.clear();
      setState(() => _myReportsCount += 1);

      await Navigator.of(context).push(
        MaterialPageRoute<void>(
          builder: (_) => LiveTrackerScreen(
            services: widget.services,
            initialIncident: created,
          ),
        ),
      );
      if (mounted) _refreshReportsCount();
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() => _submitError = e.message);
    } catch (_) {
      if (!mounted) return;
      setState(() => _submitError = 'Failed to submit report. Please retry.');
    } finally {
      if (mounted) {
        setState(() => _isSubmitting = false);
      }
    }
  }

  Future<void> _openMyReports() async {
    await Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => MyReportsScreen(services: widget.services),
      ),
    );
    if (mounted) _refreshReportsCount();
  }

  @override
  Widget build(BuildContext context) {
    final severityColor = ObsidianColors.severityColor(_severity);
    final severityLabel = ObsidianColors.severityLabel(_severity);
    final charCount = _descriptionController.text.length;

    return Scaffold(
      backgroundColor: ObsidianColors.bgCanvas,
      resizeToAvoidBottomInset: true,
      body: Column(
        children: [
          // Top Map Viewport with centered crosshair pin
          Expanded(
            child: Stack(
              children: [
                FlutterMap(
                  mapController: _mapController,
                  options: MapOptions(
                    initialCenter: _selectedPoint,
                    initialZoom: AppConfig.defaultZoom,
                    minZoom: 4,
                    maxZoom: 19,
                    backgroundColor: ObsidianColors.mapLand,
                    onPositionChanged: (MapCamera camera, bool hasGesture) {
                      if (hasGesture) {
                        setState(() {
                          _selectedPoint = camera.center;
                        });
                      }
                    },
                  ),
                  children: [
                    TileLayer(
                      urlTemplate: AppConfig.mapTileUrl,
                      userAgentPackageName: AppConfig.mapUserAgent,
                    ),
                    const RichAttributionWidget(
                      attributions: [
                        TextSourceAttribution('© OpenStreetMap / CARTO'),
                      ],
                    ),
                  ],
                ),

                // Fixed center pin reticle + hint pill
                IgnorePointer(
                  child: Center(
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        IncidentPinMarker(
                          severity: _severity,
                          isPending: true,
                          size: 46,
                        ),
                        const SizedBox(height: 10),
                        Container(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 12,
                            vertical: 5,
                          ),
                          decoration: BoxDecoration(
                            color: ObsidianColors.bgCanvas.withValues(alpha: 0.88),
                            borderRadius:
                            BorderRadius.circular(ObsidianRadii.sm),
                            border: Border.all(
                              color: ObsidianColors.borderSubtle,
                            ),
                          ),
                          child: Text(
                            'Drag map to adjust pin',
                            style: ObsidianText.secondary(
                              color: ObsidianColors.inkSecondary,
                            ).copyWith(fontSize: 11),
                          ),
                        ),
                      ],
                    ),
                  ),
                ),

                // Top floating status bar: GPS dot + coords + My Reports button
                SafeArea(
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(16, 10, 16, 0),
                    child: Column(
                      children: [
                        Container(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 12,
                            vertical: 8,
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
                                  color: _isAcquiringGps
                                      ? ObsidianColors.operatorBusy
                                      : (_hasLiveGps
                                      ? ObsidianColors.operatorAvailable
                                      : ObsidianColors.operatorStale),
                                ),
                              ),
                              const SizedBox(width: 8),
                              Expanded(
                                child: Text(
                                  Formatters.coords(
                                    _selectedPoint.latitude,
                                    _selectedPoint.longitude,
                                  ),
                                  overflow: TextOverflow.ellipsis,
                                  style: ObsidianText.coordinate(),
                                ),
                              ),
                              const SizedBox(width: 8),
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
                                  onTap: _openMyReports,
                                  borderRadius:
                                  BorderRadius.circular(ObsidianRadii.sm),
                                  child: Padding(
                                    padding: const EdgeInsets.symmetric(
                                      horizontal: 10,
                                      vertical: 6,
                                    ),
                                    child: Text(
                                      'My Reports ($_myReportsCount)',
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
                        ),
                        if (_gpsBannerMessage != null) ...[
                          const SizedBox(height: 8),
                          Container(
                            width: double.infinity,
                            padding: const EdgeInsets.symmetric(
                              horizontal: 12,
                              vertical: 8,
                            ),
                            decoration: BoxDecoration(
                              color: ObsidianColors.bgSurface.withValues(alpha: 0.95),
                              borderRadius:
                              BorderRadius.circular(ObsidianRadii.md),
                              border: Border.all(
                                color: ObsidianColors.operatorStale,
                              ),
                            ),
                            child: Row(
                              children: [
                                Expanded(
                                  child: Text(
                                    _gpsBannerMessage!,
                                    style: ObsidianText.secondary(
                                      color: ObsidianColors.inkPrimary,
                                    ).copyWith(fontSize: 11),
                                  ),
                                ),
                                TextButton(
                                  onPressed: _permissionDeniedForever
                                      ? () => widget.services.locationService
                                      .openAppSettings()
                                      : () => _acquireGps(moveCamera: true),
                                  style: TextButton.styleFrom(
                                    foregroundColor:
                                    ObsidianColors.operatorStale,
                                    padding: const EdgeInsets.symmetric(
                                      horizontal: 8,
                                    ),
                                    minimumSize: const Size(0, 28),
                                  ),
                                  child: Text(
                                    _permissionDeniedForever
                                        ? 'Settings'
                                        : 'Retry',
                                    style: ObsidianText.id(
                                      color: ObsidianColors.operatorStale,
                                    ),
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ],
                      ],
                    ),
                  ),
                ),

                // Floating recenter GPS button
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
                      onTap: () => _acquireGps(moveCamera: true),
                      borderRadius: BorderRadius.circular(ObsidianRadii.md),
                      child: SizedBox(
                        width: 40,
                        height: 40,
                        child: _isAcquiringGps
                            ? const Padding(
                          padding: EdgeInsets.all(11),
                          child: CircularProgressIndicator(
                            strokeWidth: 2,
                            color: ObsidianColors.inkPrimary,
                          ),
                        )
                            : const Icon(
                          Icons.my_location,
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

          // Bottom Report Emergency Sheet (matches Penpot 07)
          Container(
            width: double.infinity,
            constraints: BoxConstraints(
              maxHeight: (MediaQuery.sizeOf(context).height -
                  MediaQuery.viewInsetsOf(context).bottom) *
                  0.7,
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
                padding: const EdgeInsets.fromLTRB(20, 18, 20, 14),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Row(
                      children: [
                        Text(
                          'Report Emergency',
                          style: ObsidianText.screenTitle().copyWith(
                            fontSize: 19,
                          ),
                        ),
                        const Spacer(),
                        Text(
                          'S$_severity  •  $severityLabel',
                          style: ObsidianText.id(color: severityColor),
                        ),
                      ],
                    ),
                    const SizedBox(height: 16),

                    Text(
                      'SEVERITY LEVEL (1 MINOR → 5 CRITICAL)',
                      style: ObsidianText.section(),
                    ),
                    const SizedBox(height: 10),
                    SeverityPicker(
                      selected: _severity,
                      onChanged: (value) => setState(() => _severity = value),
                    ),
                    const SizedBox(height: 16),

                    Row(
                      children: [
                        Text(
                          'SHORT DESCRIPTION',
                          style: ObsidianText.section(),
                        ),
                        const Spacer(),
                        Text(
                          '$charCount / 255',
                          style: ObsidianText.timestamp(
                            color: charCount > 240
                                ? ObsidianColors.incidentS4
                                : ObsidianColors.inkMuted,
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 8),
                    TextField(
                      controller: _descriptionController,
                      maxLines: 3,
                      maxLength: 255,
                      style: ObsidianText.body(),
                      decoration: const InputDecoration(
                        counterText: '',
                        fillColor: ObsidianColors.bgCanvas,
                        hintText:
                        'Describe the emergency, landmark, or immediate danger...',
                      ),
                    ),

                    if (_submitError != null) ...[
                      const SizedBox(height: 10),
                      Text(
                        _submitError!,
                        style: ObsidianText.secondary(
                          color: ObsidianColors.incidentS5Marker,
                        ),
                      ),
                    ],

                    const SizedBox(height: 16),
                    ObsidianEmergencyButton(
                      label: 'Dispatch Emergency Unit',
                      isLoading: _isSubmitting,
                      onPressed: _submitIncident,
                    ),
                    const SizedBox(height: 10),
                    Center(
                      child: Text(
                        'Nearest available response unit is auto-assigned upon submit.',
                        textAlign: TextAlign.center,
                        style: ObsidianText.secondary(
                          color: ObsidianColors.inkMuted,
                        ).copyWith(fontSize: 11),
                      ),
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
