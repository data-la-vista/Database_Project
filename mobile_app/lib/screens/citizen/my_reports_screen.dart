import 'package:flutter/material.dart';

import '../../models/incident_models.dart';
import '../../services/api_client.dart';
import '../../services/app_services.dart';
import '../../theme/obsidian_theme.dart';
import '../../utils/formatters.dart';
import '../../widgets/obsidian_widgets.dart';
import 'live_tracker_screen.dart';

/// Mirror of Penpot `07 — Citizen Mobile` -> `Citizen / History / My Reports`.
///
/// Displays the citizen's active reports (tappable to jump into `LiveTrackerScreen`)
/// and resolved history loaded from `GET /api/incidents/mine`.
class MyReportsScreen extends StatefulWidget {
  const MyReportsScreen({
    super.key,
    required this.services,
  });

  final AppServices services;

  @override
  State<MyReportsScreen> createState() => _MyReportsScreenState();
}

class _MyReportsScreenState extends State<MyReportsScreen> {
  List<IncidentRecord> _incidents = const [];
  bool _isLoading = true;
  String? _errorMessage;

  @override
  void initState() {
    super.initState();
    _loadReports();
  }

  Future<void> _loadReports() async {
    setState(() {
      _isLoading = true;
      _errorMessage = null;
    });

    try {
      final list = await widget.services.incidentService.getMyIncidents();
      if (!mounted) return;
      setState(() {
        _incidents = list;
        _isLoading = false;
      });
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _errorMessage = e.message;
        _isLoading = false;
      });
    } catch (_) {
      if (!mounted) return;
      setState(() {
        _errorMessage = 'Failed to load your reports. Pull to retry.';
        _isLoading = false;
      });
    }
  }

  Future<void> _openTracker(IncidentRecord incident) async {
    await Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => LiveTrackerScreen(
          services: widget.services,
          initialIncident: incident,
        ),
      ),
    );
    if (mounted) _loadReports();
  }

  @override
  Widget build(BuildContext context) {
    final active = _incidents.where((i) => i.isActive).toList();
    final resolved = _incidents.where((i) => !i.isActive).toList();

    return Scaffold(
      backgroundColor: ObsidianColors.bgCanvas,
      body: SafeArea(
        child: Column(
          children: [
            // Top bar matching Penpot (← Map | My Reports | N TOTAL + Sign out)
            Container(
              height: 54,
              padding: const EdgeInsets.symmetric(horizontal: 12),
              decoration: const BoxDecoration(
                color: ObsidianColors.bgCanvas,
                border: Border(
                  bottom: BorderSide(color: ObsidianColors.borderSubtle),
                ),
              ),
              child: Row(
                children: [
                  TextButton.icon(
                    onPressed: () => Navigator.of(context).pop(),
                    icon: const Icon(
                      Icons.arrow_back,
                      size: 16,
                      color: ObsidianColors.inkSecondary,
                    ),
                    label: Text(
                      'Map',
                      style: ObsidianText.secondary(
                        color: ObsidianColors.inkSecondary,
                      ),
                    ),
                  ),
                  Expanded(
                    child: Center(
                      child: Text(
                        'My Reports',
                        style: ObsidianText.panelTitle().copyWith(fontSize: 16),
                      ),
                    ),
                  ),
                  Text(
                    '${_incidents.length} TOTAL',
                    style: ObsidianText.timestamp(
                      color: ObsidianColors.inkMuted,
                    ),
                  ),
                  IconButton(
                    tooltip: 'Sign Out',
                    onPressed: () => widget.services.authService.logout(),
                    icon: const Icon(
                      Icons.logout,
                      size: 17,
                      color: ObsidianColors.inkMuted,
                    ),
                  ),
                ],
              ),
            ),

            // Body
            Expanded(
              child: _isLoading
                  ? const Center(
                      child: CircularProgressIndicator(
                        color: ObsidianColors.inkPrimary,
                        strokeWidth: 2,
                      ),
                    )
                  : _errorMessage != null
                      ? Center(
                          child: Padding(
                            padding: const EdgeInsets.all(24),
                            child: Column(
                              mainAxisSize: MainAxisSize.min,
                              children: [
                                Text(
                                  _errorMessage!,
                                  textAlign: TextAlign.center,
                                  style: ObsidianText.secondary(
                                    color: ObsidianColors.inkSecondary,
                                  ),
                                ),
                                const SizedBox(height: 16),
                                SizedBox(
                                  width: 140,
                                  child: ObsidianSecondaryButton(
                                    label: 'Retry',
                                    height: 40,
                                    onPressed: _loadReports,
                                  ),
                                ),
                              ],
                            ),
                          ),
                        )
                      : RefreshIndicator(
                          color: ObsidianColors.inkPrimary,
                          backgroundColor: ObsidianColors.bgElevated,
                          onRefresh: _loadReports,
                          child: _incidents.isEmpty
                              ? ListView(
                                  padding: const EdgeInsets.all(32),
                                  children: [
                                    const SizedBox(height: 80),
                                    Text(
                                      'No emergency reports yet.',
                                      textAlign: TextAlign.center,
                                      style: ObsidianText.panelTitle(),
                                    ),
                                    const SizedBox(height: 8),
                                    Text(
                                      'Tap below whenever you need rapid response dispatch.',
                                      textAlign: TextAlign.center,
                                      style: ObsidianText.secondary(),
                                    ),
                                  ],
                                )
                              : ListView(
                                  padding: const EdgeInsets.fromLTRB(
                                    20,
                                    20,
                                    20,
                                    24,
                                  ),
                                  children: [
                                    if (active.isNotEmpty) ...[
                                      Text(
                                        'ACTIVE REPORT (${active.length})',
                                        style: ObsidianText.section(),
                                      ),
                                      const SizedBox(height: 12),
                                      for (final inc in active) ...[
                                        _ActiveReportCard(
                                          incident: inc,
                                          onTap: () => _openTracker(inc),
                                        ),
                                        const SizedBox(height: 12),
                                      ],
                                      const SizedBox(height: 16),
                                    ],
                                    Text(
                                      'RESOLVED HISTORY (${resolved.length})',
                                      style: ObsidianText.section(),
                                    ),
                                    const SizedBox(height: 10),
                                    const Divider(
                                      color: ObsidianColors.borderSubtle,
                                      height: 1,
                                    ),
                                    if (resolved.isEmpty)
                                      Padding(
                                        padding: const EdgeInsets.symmetric(
                                          vertical: 20,
                                        ),
                                        child: Text(
                                          'No resolved reports yet.',
                                          style: ObsidianText.secondary(
                                            color: ObsidianColors.inkMuted,
                                          ),
                                        ),
                                      )
                                    else
                                      for (final inc in resolved)
                                        _ResolvedReportRow(
                                          incident: inc,
                                          onTap: () => _openTracker(inc),
                                        ),
                                  ],
                                ),
                        ),
            ),

            // Pinned bottom emergency CTA
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 10, 20, 16),
              child: ObsidianEmergencyButton(
                label: 'Report New Emergency',
                onPressed: () {
                  Navigator.of(context).popUntil((r) => r.isFirst);
                },
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _ActiveReportCard extends StatelessWidget {
  const _ActiveReportCard({
    required this.incident,
    required this.onTap,
  });

  final IncidentRecord incident;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final borderColor = incident.status == IncidentStatus.pending
        ? ObsidianColors.operatorStale
        : ObsidianColors.operatorBusy;
    final assignment = incident.assignment;
    final statusText = incident.status.wireValue;
    final footerText = assignment != null
        ? '${Formatters.operatorCode(assignment.operatorId)} ${assignment.operatorName} '
            '${incident.status == IncidentStatus.arrived ? 'on scene' : 'en route'}  •  Tap to track live →'
        : 'Searching for nearest available unit  •  Tap to track live →';

    return Material(
      color: ObsidianColors.bgSurface,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(ObsidianRadii.lg),
        side: BorderSide(color: borderColor, width: 1.2),
      ),
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(ObsidianRadii.lg),
        child: Padding(
          padding: const EdgeInsets.all(16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  SeverityDot(severity: incident.severity),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Text(
                      'S${incident.severity} ${ObsidianColors.severityLabel(incident.severity)}  •  '
                      '${Formatters.incidentCode(incident.incidentId)}',
                      style: ObsidianText.id(),
                    ),
                  ),
                  Text(
                    statusText,
                    style: ObsidianText.timestamp(color: borderColor)
                        .copyWith(fontWeight: FontWeight.w700),
                  ),
                ],
              ),
              const SizedBox(height: 10),
              Text(
                incident.description,
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: ObsidianText.body(),
              ),
              const SizedBox(height: 12),
              Text(
                footerText,
                style: ObsidianText.timestamp(color: borderColor),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _ResolvedReportRow extends StatelessWidget {
  const _ResolvedReportRow({
    required this.incident,
    required this.onTap,
  });

  final IncidentRecord incident;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final assignment = incident.assignment;
    final resolvedDate = assignment?.resolvedAt ?? incident.createdAt;
    final response = incident.responseDuration;

    final metaParts = <String>[
      if (resolvedDate != null)
        'RESOLVED ${Formatters.shortDate(resolvedDate)}',
      if (response != null) 'Response ${Formatters.mmSs(response)}',
      if (assignment != null) Formatters.operatorCode(assignment.operatorId),
    ];

    return InkWell(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(vertical: 16),
        decoration: const BoxDecoration(
          border: Border(
            bottom: BorderSide(color: ObsidianColors.borderSubtle),
          ),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                SeverityDot(severity: incident.severity),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    'S${incident.severity} ${ObsidianColors.severityLabel(incident.severity)}  •  '
                    '${Formatters.incidentCode(incident.incidentId)}',
                    style: ObsidianText.id(),
                  ),
                ),
                Text(
                  'RESOLVED',
                  style: ObsidianText.timestamp(
                    color: ObsidianColors.operatorAvailable,
                  ).copyWith(fontWeight: FontWeight.w700),
                ),
              ],
            ),
            const SizedBox(height: 8),
            Text(
              incident.description,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: ObsidianText.secondary(
                color: ObsidianColors.inkSecondary,
              ),
            ),
            if (metaParts.isNotEmpty) ...[
              const SizedBox(height: 10),
              Text(
                metaParts.join('  •  '),
                style: ObsidianText.timestamp(color: ObsidianColors.inkMuted),
              ),
            ],
          ],
        ),
      ),
    );
  }
}
