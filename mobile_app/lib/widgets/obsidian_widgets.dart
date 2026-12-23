import 'package:flutter/material.dart';

import '../models/incident_models.dart';
import '../theme/obsidian_theme.dart';

/// Primary Monochrome CTA (#F2F3F5 bg / #090A0B ink, 50px height).
class ObsidianPrimaryButton extends StatelessWidget {
  const ObsidianPrimaryButton({
    super.key,
    required this.label,
    required this.onPressed,
    this.isLoading = false,
  });

  final String label;
  final VoidCallback? onPressed;
  final bool isLoading;

  @override
  Widget build(BuildContext context) {
    final enabled = onPressed != null && !isLoading;
    return SizedBox(
      width: double.infinity,
      height: 50,
      child: Material(
        color: enabled
            ? ObsidianColors.actionPrimaryBg
            : ObsidianColors.bgElevated,
        borderRadius: BorderRadius.circular(ObsidianRadii.md),
        child: InkWell(
          onTap: enabled ? onPressed : null,
          borderRadius: BorderRadius.circular(ObsidianRadii.md),
          child: Center(
            child: isLoading
                ? const SizedBox(
                    width: 18,
                    height: 18,
                    child: CircularProgressIndicator(
                      strokeWidth: 2,
                      color: ObsidianColors.actionPrimaryFg,
                    ),
                  )
                : Text(
                    label,
                    style: ObsidianText.panelTitle(
                      color: enabled
                          ? ObsidianColors.actionPrimaryFg
                          : ObsidianColors.inkMuted,
                    ).copyWith(fontSize: 14, fontWeight: FontWeight.w600),
                  ),
          ),
        ),
      ),
    );
  }
}

/// Smoked Oxblood Emergency CTA (#872326 fill, #A83337 60% hairline border).
class ObsidianEmergencyButton extends StatelessWidget {
  const ObsidianEmergencyButton({
    super.key,
    required this.label,
    required this.onPressed,
    this.isLoading = false,
  });

  final String label;
  final VoidCallback? onPressed;
  final bool isLoading;

  @override
  Widget build(BuildContext context) {
    final enabled = onPressed != null && !isLoading;
    return SizedBox(
      width: double.infinity,
      height: 50,
      child: Material(
        color: enabled
            ? ObsidianColors.actionEmergencyBg
            : ObsidianColors.bgElevated,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(ObsidianRadii.md),
          side: BorderSide(
            color: enabled
                ? ObsidianColors.actionEmergencyBorder
                : ObsidianColors.borderSubtle,
          ),
        ),
        child: InkWell(
          onTap: enabled ? onPressed : null,
          borderRadius: BorderRadius.circular(ObsidianRadii.md),
          child: Center(
            child: isLoading
                ? const SizedBox(
                    width: 18,
                    height: 18,
                    child: CircularProgressIndicator(
                      strokeWidth: 2,
                      color: ObsidianColors.inkPrimary,
                    ),
                  )
                : Text(
                    label.toUpperCase(),
                    style: ObsidianText.monoButton(
                      color: enabled
                          ? ObsidianColors.inkPrimary
                          : ObsidianColors.inkMuted,
                    ),
                  ),
          ),
        ),
      ),
    );
  }
}

/// Secondary Outlined Obsidian Button (#1B1D21 bg / #272A30 hairline border).
class ObsidianSecondaryButton extends StatelessWidget {
  const ObsidianSecondaryButton({
    super.key,
    required this.label,
    required this.onPressed,
    this.height = 48,
  });

  final String label;
  final VoidCallback? onPressed;
  final double height;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: double.infinity,
      height: height,
      child: Material(
        color: ObsidianColors.bgElevated,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(ObsidianRadii.md),
          side: const BorderSide(color: ObsidianColors.borderSubtle),
        ),
        child: InkWell(
          onTap: onPressed,
          borderRadius: BorderRadius.circular(ObsidianRadii.md),
          child: Center(
            child: Text(
              label,
              style: ObsidianText.panelTitle(color: ObsidianColors.inkPrimary)
                  .copyWith(fontSize: 13.5),
            ),
          ),
        ),
      ),
    );
  }
}

/// Compact severity thermal dot (Penpot S1..S5 color ramp).
class SeverityDot extends StatelessWidget {
  const SeverityDot({
    super.key,
    required this.severity,
    this.size = 8,
  });

  final int severity;
  final double size;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        color: ObsidianColors.severityColor(severity),
        shape: BoxShape.circle,
      ),
    );
  }
}

/// 5-button segmented severity picker mirroring Penpot `Citizen / Report / Emergency`.
class SeverityPicker extends StatelessWidget {
  const SeverityPicker({
    super.key,
    required this.selected,
    required this.onChanged,
  });

  final int selected;
  final ValueChanged<int> onChanged;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        for (int s = 1; s <= 5; s++) ...[
          if (s > 1) const SizedBox(width: 8),
          Expanded(
            child: _SeverityTile(
              severity: s,
              isSelected: s == selected,
              onTap: () => onChanged(s),
            ),
          ),
        ],
      ],
    );
  }
}

class _SeverityTile extends StatelessWidget {
  const _SeverityTile({
    required this.severity,
    required this.isSelected,
    required this.onTap,
  });

  final int severity;
  final bool isSelected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final accent = ObsidianColors.severityColor(severity);
    return Material(
      color: isSelected ? ObsidianColors.bgElevated : ObsidianColors.bgCanvas,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(ObsidianRadii.md),
        side: BorderSide(
          color: isSelected ? accent : ObsidianColors.borderSubtle,
          width: isSelected ? 1.5 : 1.0,
        ),
      ),
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(ObsidianRadii.md),
        child: SizedBox(
          height: 56,
          child: Column(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              Text(
                '$severity',
                style: ObsidianText.id(
                  color: isSelected
                      ? ObsidianColors.inkPrimary
                      : ObsidianColors.inkSecondary,
                ).copyWith(fontSize: 14),
              ),
              const SizedBox(height: 6),
              SeverityDot(severity: severity, size: 7),
            ],
          ),
        ),
      ),
    );
  }
}

/// 4-step lifecycle stepper: Reported -> Assigned -> On Scene -> Resolved.
class LifecycleStepper extends StatelessWidget {
  const LifecycleStepper({
    super.key,
    required this.status,
  });

  final IncidentStatus status;

  static const List<String> _labels = [
    'Reported',
    'Assigned',
    'On Scene',
    'Resolved',
  ];

  @override
  Widget build(BuildContext context) {
    final activeIndex = status.stepIndex;

    return Column(
      children: [
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 14),
          child: Row(
            children: [
              for (int i = 0; i < _labels.length; i++) ...[
                _StepNode(
                  isCompleted: i < activeIndex ||
                      (i == 3 && status == IncidentStatus.resolved),
                  isCurrent:
                      i == activeIndex && status != IncidentStatus.resolved,
                ),
                if (i < _labels.length - 1)
                  Expanded(
                    child: Container(
                      height: 2,
                      color: i < activeIndex
                          ? (status == IncidentStatus.resolved
                              ? ObsidianColors.operatorAvailable
                              : ObsidianColors.operatorBusy)
                          : ObsidianColors.borderSubtle,
                    ),
                  ),
              ],
            ],
          ),
        ),
        const SizedBox(height: 8),
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            for (int i = 0; i < _labels.length; i++)
              SizedBox(
                width: 64,
                child: Text(
                  _labels[i],
                  textAlign: i == 0
                      ? TextAlign.left
                      : (i == _labels.length - 1
                          ? TextAlign.right
                          : TextAlign.center),
                  style: ObsidianText.secondary(
                    color: i == activeIndex
                        ? ObsidianColors.inkPrimary
                        : (i < activeIndex
                            ? ObsidianColors.inkSecondary
                            : ObsidianColors.inkMuted),
                  ).copyWith(
                    fontSize: 10.5,
                    fontWeight:
                        i == activeIndex ? FontWeight.w600 : FontWeight.w400,
                  ),
                ),
              ),
          ],
        ),
      ],
    );
  }
}

class _StepNode extends StatelessWidget {
  const _StepNode({
    required this.isCompleted,
    required this.isCurrent,
  });

  final bool isCompleted;
  final bool isCurrent;

  @override
  Widget build(BuildContext context) {
    if (isCompleted) {
      return Container(
        width: 14,
        height: 14,
        decoration: const BoxDecoration(
          color: ObsidianColors.operatorAvailable,
          shape: BoxShape.circle,
        ),
      );
    }
    if (isCurrent) {
      return Container(
        width: 16,
        height: 16,
        decoration: BoxDecoration(
          color: ObsidianColors.operatorBusy,
          shape: BoxShape.circle,
          border: Border.all(
            color: ObsidianColors.inkPrimary,
            width: 2,
          ),
        ),
      );
    }
    return Container(
      width: 14,
      height: 14,
      decoration: BoxDecoration(
        color: ObsidianColors.bgCanvas,
        shape: BoxShape.circle,
        border: Border.all(
          color: ObsidianColors.borderStrong,
          width: 1.5,
        ),
      ),
    );
  }
}

/// Shows a crisp Matte Obsidian floating snackbar mirroring Penpot Sonner toasts.
void showObsidianToast(
  BuildContext context,
  String message, {
  Color accent = ObsidianColors.operatorBusy,
}) {
  final messenger = ScaffoldMessenger.of(context);
  messenger.hideCurrentSnackBar();
  messenger.showSnackBar(
    SnackBar(
      behavior: SnackBarBehavior.floating,
      backgroundColor: ObsidianColors.bgElevated,
      elevation: 0,
      margin: const EdgeInsets.all(16),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(ObsidianRadii.md),
        side: BorderSide(color: accent, width: 1),
      ),
      content: Row(
        children: [
          Container(
            width: 7,
            height: 7,
            decoration: BoxDecoration(color: accent, shape: BoxShape.circle),
          ),
          const SizedBox(width: 10),
          Expanded(
            child: Text(
              message,
              style: ObsidianText.body(color: ObsidianColors.inkPrimary),
            ),
          ),
        ],
      ),
    ),
  );
}
