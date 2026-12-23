package com.example.dispatch_mobile.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Exact design tokens extracted from Penpot `Prototype` file
 * (`Direction C — Matte Obsidian`, primitive/obsidian + semantic/direction-c).
 */
object ObsidianColors {
    // Neutrals / Surfaces
    val BgCanvas = Color(0xFF090A0B) // neutral.950
    val BgSurface = Color(0xFF121316) // neutral.900
    val BgElevated = Color(0xFF1B1D21) // neutral.850
    val BorderSubtle = Color(0xFF272A30) // neutral.750
    val BorderStrong = Color(0xFF3A3F49) // neutral.650

    // Ink / Text
    val InkPrimary = Color(0xFFF2F3F5) // neutral.50
    val InkSecondary = Color(0xFF8B909A) // neutral.350
    val InkMuted = Color(0xFF636873) // neutral.450

    // Map backdrop
    val MapWater = Color(0xFF080B10)
    val MapLand = Color(0xFF0C0D0F)
    val MapArterial = Color(0xFF252930)

    // Incident Severity (Warm Thermal Dots)
    val IncidentS1 = Color(0xFF8A909C) // thermal.stone
    val IncidentS2 = Color(0xFFB2A26E) // thermal.sand
    val IncidentS3 = Color(0xFFC48641) // thermal.ochre
    val IncidentS4 = Color(0xFFB5553A) // thermal.terracotta
    val IncidentS5Fill = Color(0xFF872326) // thermal.oxblood.fill
    val IncidentS5Marker = Color(0xFFA83337) // thermal.oxblood.ring

    // Operator Telemetry (Cool Telemetry)
    val OperatorAvailable = Color(0xFF4C9A7A) // telemetry.sage
    val OperatorBusy = Color(0xFF5889C4) // telemetry.steel.base
    val OperatorRouteCase = Color(0xFF1B3350) // telemetry.steel.casing
    val OperatorOffDuty = Color(0xFF464B54) // telemetry.graphite
    val OperatorStale = Color(0xFFC48641) // thermal.ochre

    // Actions
    val ActionPrimaryBg = Color(0xFFF2F3F5)
    val ActionPrimaryFg = Color(0xFF090A0B)
    val ActionEmergencyBg = Color(0xFF872326)
    val ActionEmergencyBorder = Color(0x99A83337) // 60% opacity

    fun severityColor(severity: Int): Color = when (severity) {
        1 -> IncidentS1
        2 -> IncidentS2
        3 -> IncidentS3
        4 -> IncidentS4
        5 -> IncidentS5Marker
        else -> IncidentS3
    }

    fun severityLabel(severity: Int): String = when (severity) {
        1 -> "MINOR"
        2 -> "GUARDED"
        3 -> "ELEVATED"
        4 -> "HIGH"
        5 -> "CRITICAL"
        else -> "UNKNOWN"
    }
}

object ObsidianSpacing {
    val s1: Dp = 4.dp
    val s2: Dp = 8.dp
    val s3: Dp = 12.dp
    val s4: Dp = 16.dp
    val s6: Dp = 24.dp
    val s8: Dp = 32.dp
}

object ObsidianRadii {
    val none: Dp = 0.dp
    val sm: Dp = 4.dp
    val md: Dp = 6.dp
    val lg: Dp = 8.dp
    val xl: Dp = 12.dp
}

/** Shared typography helpers mirroring Penpot's Inter + JetBrains Mono scale. */
object ObsidianText {
    private val sans = FontFamily.SansSerif
    private val mono = FontFamily.Monospace

    fun screenTitle(color: Color = ObsidianColors.InkPrimary) = TextStyle(
        fontFamily = sans,
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 25.sp,
        color = color,
    )

    fun panelTitle(color: Color = ObsidianColors.InkPrimary) = TextStyle(
        fontFamily = sans,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 19.5.sp,
        color = color,
    )

    fun body(color: Color = ObsidianColors.InkPrimary) = TextStyle(
        fontFamily = sans,
        fontSize = 13.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 18.85.sp,
        color = color,
    )

    fun secondary(color: Color = ObsidianColors.InkSecondary) = TextStyle(
        fontFamily = sans,
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 16.8.sp,
        color = color,
    )

    fun section(color: Color = ObsidianColors.InkMuted) = TextStyle(
        fontFamily = mono,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 12.sp,
        letterSpacing = 0.4.sp,
        color = color,
    )

    fun id(color: Color = ObsidianColors.InkPrimary) = TextStyle(
        fontFamily = mono,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 13.2.sp,
        fontFeatureSettings = "tnum",
        color = color,
    )

    fun coordinate(color: Color = ObsidianColors.InkPrimary) = TextStyle(
        fontFamily = mono,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 13.75.sp,
        fontFeatureSettings = "tnum",
        color = color,
    )

    fun timestamp(color: Color = ObsidianColors.InkSecondary) = TextStyle(
        fontFamily = mono,
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 12.sp,
        fontFeatureSettings = "tnum",
        color = color,
    )

    fun kpi(color: Color = ObsidianColors.InkPrimary) = TextStyle(
        fontFamily = mono,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 20.7.sp,
        fontFeatureSettings = "tnum",
        color = color,
    )

    fun monoButton(color: Color = ObsidianColors.InkPrimary) = TextStyle(
        fontFamily = mono,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 14.4.sp,
        letterSpacing = 0.5.sp,
        color = color,
    )
}

private val ObsidianColorScheme = darkColorScheme(
    surface = ObsidianColors.BgSurface,
    background = ObsidianColors.BgCanvas,
    primary = ObsidianColors.InkPrimary,
    onPrimary = ObsidianColors.BgCanvas,
    secondary = ObsidianColors.OperatorBusy,
    error = ObsidianColors.IncidentS5Marker,
    onSurface = ObsidianColors.InkPrimary,
    onBackground = ObsidianColors.InkPrimary,
    outline = ObsidianColors.BorderSubtle,
)

@Composable
fun ObsidianTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ObsidianColorScheme,
        content = content,
    )
}
