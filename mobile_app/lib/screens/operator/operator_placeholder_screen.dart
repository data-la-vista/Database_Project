import 'package:flutter/material.dart';

import '../../config/app_config.dart';
import '../../models/auth_models.dart';
import '../../services/app_services.dart';
import '../../services/ws_client.dart';
import '../../theme/obsidian_theme.dart';
import '../../utils/formatters.dart';
import '../../widgets/obsidian_widgets.dart';

/// Handoff shell for **Student 4** (Operator Mobile Screens — Penpot page 05).
///
/// Student 4 replaces this widget inside `lib/screens/operator/` using the
/// already-wired shared plumbing:
///   - `services.operatorService` (`goOnDuty`, `goOffDuty`, `updateLocation`,
///     `getMyAssignment`, `markArrived`, `markResolved`)
///   - `services.wsClient.onEvent` (live assignment push + auto-reconnect)
///   - `services.locationService` (runtime GPS permissions + position fixes)
///   - `lib/widgets/map_markers.dart` (`IncidentPinMarker`,
///     `OperatorChevronMarker`, `buildCasedRouteLayer`)
class OperatorPlaceholderScreen extends StatelessWidget {
  const OperatorPlaceholderScreen({
    super.key,
    required this.services,
    required this.user,
  });

  final AppServices services;
  final UserSummary user;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: ObsidianColors.bgCanvas,
      body: SafeArea(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Container(
                    width: 24,
                    height: 3,
                    color: ObsidianColors.operatorBusy,
                  ),
                  const SizedBox(width: 10),
                  Text(
                    'OPERATOR SHELL  •  ${Formatters.operatorCode(user.id)}',
                    style: ObsidianText.section(
                      color: ObsidianColors.operatorBusy,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 14),
              Text(
                'Ready for Student 4',
                style: ObsidianText.screenTitle(),
              ),
              const SizedBox(height: 6),
              Text(
                'Signed in as ${user.fullName} (${user.email}). '
                'Shared auth, REST, WebSocket, GPS, and OSM map helpers are wired.',
                style: ObsidianText.secondary(),
              ),
              const SizedBox(height: 24),
              Container(
                width: double.infinity,
                padding: const EdgeInsets.all(16),
                decoration: BoxDecoration(
                  color: ObsidianColors.bgSurface,
                  borderRadius: BorderRadius.circular(ObsidianRadii.lg),
                  border: Border.all(color: ObsidianColors.borderSubtle),
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('SHARED PLUMBING STATUS', style: ObsidianText.section()),
                    const SizedBox(height: 12),
                    const _StatusRow(
                      label: 'REST API Base',
                      value: AppConfig.apiBaseUrl,
                      color: ObsidianColors.operatorAvailable,
                    ),
                    const SizedBox(height: 10),
                    ValueListenableBuilder<WsConnectionState>(
                      valueListenable: services.wsClient.connectionState,
                      builder: (context, state, _) {
                        final isConnected =
                            state == WsConnectionState.connected;
                        return _StatusRow(
                          label: 'WebSocket',
                          value: state.name.toUpperCase(),
                          color: isConnected
                              ? ObsidianColors.operatorAvailable
                              : ObsidianColors.operatorStale,
                        );
                      },
                    ),
                    const SizedBox(height: 10),
                    const _StatusRow(
                      label: 'OperatorService',
                      value: 'READY (6 ENDPOINTS)',
                      color: ObsidianColors.operatorAvailable,
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 20),
              Container(
                width: double.infinity,
                padding: const EdgeInsets.all(16),
                decoration: BoxDecoration(
                  color: ObsidianColors.bgSurface,
                  borderRadius: BorderRadius.circular(ObsidianRadii.lg),
                  border: Border.all(color: ObsidianColors.borderSubtle),
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('PENPOT PAGE 05 SCREENS', style: ObsidianText.section()),
                    const SizedBox(height: 10),
                    Text(
                      '• Operator / Standby / On Duty\n'
                      '• Operator / Incident / En Route\n'
                      '• Operator / Incident / On Scene\n'
                      '• Operator / Incident / Chain-Dispatch Handoff',
                      style: ObsidianText.secondary(
                        color: ObsidianColors.inkSecondary,
                      ).copyWith(height: 1.65),
                    ),
                  ],
                ),
              ),
              const Spacer(),
              ObsidianSecondaryButton(
                label: 'Sign Out',
                onPressed: () => services.authService.logout(),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _StatusRow extends StatelessWidget {
  const _StatusRow({
    required this.label,
    required this.value,
    required this.color,
  });

  final String label;
  final String value;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        Container(
          width: 7,
          height: 7,
          decoration: BoxDecoration(color: color, shape: BoxShape.circle),
        ),
        const SizedBox(width: 8),
        Text(label, style: ObsidianText.secondary()),
        const Spacer(),
        Flexible(
          child: Text(
            value,
            overflow: TextOverflow.ellipsis,
            style: ObsidianText.timestamp(color: color),
          ),
        ),
      ],
    );
  }
}
