import 'package:flutter/material.dart';
import 'package:google_fonts/google_fonts.dart';

/// Exact design tokens extracted from Penpot `Prototype` file
/// (`Direction C — Matte Obsidian`, primitive/obsidian + semantic/direction-c).
class ObsidianColors {
  ObsidianColors._();

  // Neutrals / Surfaces
  static const Color bgCanvas = Color(0xFF090A0B); // neutral.950
  static const Color bgSurface = Color(0xFF121316); // neutral.900
  static const Color bgElevated = Color(0xFF1B1D21); // neutral.850
  static const Color borderSubtle = Color(0xFF272A30); // neutral.750
  static const Color borderStrong = Color(0xFF3A3F49); // neutral.650

  // Ink / Text
  static const Color inkPrimary = Color(0xFFF2F3F5); // neutral.50
  static const Color inkSecondary = Color(0xFF8B909A); // neutral.350
  static const Color inkMuted = Color(0xFF636873); // neutral.450

  // Map backdrop
  static const Color mapWater = Color(0xFF080B10);
  static const Color mapLand = Color(0xFF0C0D0F);
  static const Color mapArterial = Color(0xFF252930);

  // Incident Severity (Warm Thermal Dots)
  static const Color incidentS1 = Color(0xFF8A909C); // thermal.stone
  static const Color incidentS2 = Color(0xFFB2A26E); // thermal.sand
  static const Color incidentS3 = Color(0xFFC48641); // thermal.ochre
  static const Color incidentS4 = Color(0xFFB5553A); // thermal.terracotta
  static const Color incidentS5Fill = Color(0xFF872326); // thermal.oxblood.fill
  static const Color incidentS5Marker = Color(0xFFA83337); // thermal.oxblood.ring

  // Operator Telemetry (Cool Telemetry)
  static const Color operatorAvailable = Color(0xFF4C9A7A); // telemetry.sage
  static const Color operatorBusy = Color(0xFF5889C4); // telemetry.steel.base
  static const Color operatorRouteCase = Color(0xFF1B3350); // telemetry.steel.casing
  static const Color operatorOffDuty = Color(0xFF464B54); // telemetry.graphite
  static const Color operatorStale = Color(0xFFC48641); // thermal.ochre

  // Actions
  static const Color actionPrimaryBg = Color(0xFFF2F3F5);
  static const Color actionPrimaryFg = Color(0xFF090A0B);
  static const Color actionEmergencyBg = Color(0xFF872326);
  static const Color actionEmergencyBorder = Color(0x99A83337); // 60% opacity

  static Color severityColor(int severity) {
    switch (severity) {
      case 1:
        return incidentS1;
      case 2:
        return incidentS2;
      case 3:
        return incidentS3;
      case 4:
        return incidentS4;
      case 5:
        return incidentS5Marker;
      default:
        return incidentS3;
    }
  }

  static String severityLabel(int severity) {
    switch (severity) {
      case 1:
        return 'MINOR';
      case 2:
        return 'GUARDED';
      case 3:
        return 'ELEVATED';
      case 4:
        return 'HIGH';
      case 5:
        return 'CRITICAL';
      default:
        return 'UNKNOWN';
    }
  }
}

class ObsidianSpacing {
  ObsidianSpacing._();

  static const double s1 = 4;
  static const double s2 = 8;
  static const double s3 = 12;
  static const double s4 = 16;
  static const double s6 = 24;
  static const double s8 = 32;
}

class ObsidianRadii {
  ObsidianRadii._();

  static const double none = 0;
  static const double sm = 4;
  static const double md = 6;
  static const double lg = 8;
  static const double xl = 12;
}

/// Shared typography helpers mirroring Penpot's Inter + JetBrains Mono scale.
class ObsidianText {
  ObsidianText._();

  static TextStyle screenTitle({Color color = ObsidianColors.inkPrimary}) =>
      GoogleFonts.inter(
        fontSize: 20,
        fontWeight: FontWeight.w700,
        height: 1.25,
        color: color,
      );

  static TextStyle panelTitle({Color color = ObsidianColors.inkPrimary}) =>
      GoogleFonts.inter(
        fontSize: 15,
        fontWeight: FontWeight.w600,
        height: 1.3,
        color: color,
      );

  static TextStyle body({Color color = ObsidianColors.inkPrimary}) =>
      GoogleFonts.inter(
        fontSize: 13,
        fontWeight: FontWeight.w400,
        height: 1.45,
        color: color,
      );

  static TextStyle secondary({Color color = ObsidianColors.inkSecondary}) =>
      GoogleFonts.inter(
        fontSize: 12,
        fontWeight: FontWeight.w400,
        height: 1.4,
        color: color,
      );

  static TextStyle section({Color color = ObsidianColors.inkMuted}) =>
      GoogleFonts.jetBrainsMono(
        fontSize: 10,
        fontWeight: FontWeight.w700,
        height: 1.2,
        letterSpacing: 0.4,
        color: color,
      );

  static TextStyle id({Color color = ObsidianColors.inkPrimary}) =>
      GoogleFonts.jetBrainsMono(
        fontSize: 11,
        fontWeight: FontWeight.w700,
        height: 1.2,
        color: color,
      );

  static TextStyle coordinate({Color color = ObsidianColors.inkPrimary}) =>
      GoogleFonts.jetBrainsMono(
        fontSize: 11,
        fontWeight: FontWeight.w500,
        height: 1.25,
        color: color,
      );

  static TextStyle timestamp({Color color = ObsidianColors.inkSecondary}) =>
      GoogleFonts.jetBrainsMono(
        fontSize: 10,
        fontWeight: FontWeight.w500,
        height: 1.2,
        color: color,
      );

  static TextStyle kpi({Color color = ObsidianColors.inkPrimary}) =>
      GoogleFonts.jetBrainsMono(
        fontSize: 18,
        fontWeight: FontWeight.w700,
        height: 1.15,
        color: color,
      );

  static TextStyle monoButton({Color color = ObsidianColors.inkPrimary}) =>
      GoogleFonts.jetBrainsMono(
        fontSize: 12,
        fontWeight: FontWeight.w700,
        height: 1.2,
        letterSpacing: 0.5,
        color: color,
      );
}

ThemeData buildObsidianTheme() {
  final baseText = GoogleFonts.interTextTheme(ThemeData.dark().textTheme);
  return ThemeData(
    useMaterial3: true,
    brightness: Brightness.dark,
    scaffoldBackgroundColor: ObsidianColors.bgCanvas,
    colorScheme: const ColorScheme.dark(
      surface: ObsidianColors.bgSurface,
      primary: ObsidianColors.inkPrimary,
      onPrimary: ObsidianColors.bgCanvas,
      secondary: ObsidianColors.operatorBusy,
      error: ObsidianColors.incidentS5Marker,
      onSurface: ObsidianColors.inkPrimary,
      outline: ObsidianColors.borderSubtle,
    ),
    textTheme: baseText.apply(
      bodyColor: ObsidianColors.inkPrimary,
      displayColor: ObsidianColors.inkPrimary,
    ),
    dividerColor: ObsidianColors.borderSubtle,
    inputDecorationTheme: InputDecorationTheme(
      filled: true,
      fillColor: ObsidianColors.bgSurface,
      contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
      hintStyle: ObsidianText.body(color: ObsidianColors.inkMuted),
      enabledBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(ObsidianRadii.md),
        borderSide: const BorderSide(color: ObsidianColors.borderSubtle),
      ),
      focusedBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(ObsidianRadii.md),
        borderSide: const BorderSide(color: ObsidianColors.borderStrong, width: 1.2),
      ),
      errorBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(ObsidianRadii.md),
        borderSide: const BorderSide(color: ObsidianColors.incidentS5Marker),
      ),
      focusedErrorBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(ObsidianRadii.md),
        borderSide: const BorderSide(color: ObsidianColors.incidentS5Marker, width: 1.4),
      ),
    ),
  );
}
