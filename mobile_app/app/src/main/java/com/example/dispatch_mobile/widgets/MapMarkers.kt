package com.example.dispatch_mobile.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.dispatch_mobile.config.AppConfig
import com.example.dispatch_mobile.theme.ObsidianColors
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polyline
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Incident Dot Marker matching Penpot `04 — Map & Geospatial Patterns`.
 *
 * - PENDING: ringed hollow-halo thermal dot
 * - ASSIGNED / ARRIVED: solid thermal dot with crisp outer halo
 */
@Composable
fun IncidentPinMarker(
    severity: Int,
    modifier: Modifier = Modifier,
    isPending: Boolean = true,
    size: Dp = 44.dp,
) {
    val ringColor = ObsidianColors.severityColor(severity)
    val fillColor = if (severity == 5 && !isPending) {
        ObsidianColors.IncidentS5Fill
    } else {
        ringColor
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .background(ringColor.copy(alpha = 0.14f), CircleShape)
                .border(
                    width = if (isPending) 1.8.dp else 1.4.dp,
                    color = ringColor,
                    shape = CircleShape,
                ),
        )
        Box(
            modifier = Modifier
                .size(size * 0.30f)
                .background(fillColor, CircleShape),
        )
    }
}

/** Creates a crisp osmdroid marker drawable for the thermal Incident dot. */
fun createIncidentPinDrawable(
    context: Context,
    severity: Int,
    isPending: Boolean,
    sizeDp: Float = 46f,
): BitmapDrawable {
    val density = context.resources.displayMetrics.density
    val sizePx = (sizeDp * density).roundToInt().coerceAtLeast(16)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cx = sizePx / 2f
    val cy = sizePx / 2f

    val ringColor = ObsidianColors.severityColor(severity)
    val fillColor = if (severity == 5 && !isPending) {
        ObsidianColors.IncidentS5Fill
    } else {
        ringColor
    }
    val strokePx = (if (isPending) 1.8f else 1.4f) * density
    val radius = (sizePx / 2f) - strokePx

    val haloFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ringColor.copy(alpha = 0.14f).toArgb()
        style = Paint.Style.FILL
    }
    val haloStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ringColor.toArgb()
        strokeWidth = strokePx
        style = Paint.Style.STROKE
    }
    val dotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fillColor.toArgb()
        style = Paint.Style.FILL
    }

    canvas.drawCircle(cx, cy, radius, haloFill)
    canvas.drawCircle(cx, cy, radius, haloStroke)
    canvas.drawCircle(cx, cy, sizePx * 0.15f, dotFill)

    return BitmapDrawable(context.resources, bitmap)
}

/**
 * Creates a crisp directional chevron marker drawable (Cool Telemetry) with optional
 * floating monospace label pill above it. Zero hue overlap with warm incident dots!
 */
fun createOperatorChevronDrawable(
    context: Context,
    colorArgb: Int,
    label: String? = null,
    headingRadians: Double = 0.0,
): BitmapDrawable {
    val density = context.resources.displayMetrics.density
    val chevronSize = 20f * density
    val gapPx = 6f * density
    val borderPx = 1f * density

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorArgb
        textSize = 10f * density
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    val pillPadH = 8f * density
    val pillPadV = 4f * density
    val pillWidth = if (label != null) {
        textPaint.measureText(label) + pillPadH * 2f
    } else {
        0f
    }
    val fontMetrics = textPaint.fontMetrics
    val textHeight = fontMetrics.descent - fontMetrics.ascent
    val pillHeight = if (label != null) textHeight + pillPadV * 2f else 0f

    val chevronBounds = (chevronSize * 1.45f).roundToInt()
    val widthPx = maxOf(pillWidth + borderPx * 2f, chevronBounds.toFloat()).roundToInt().coerceAtLeast(32)
    val heightPx = ((if (label != null) pillHeight + gapPx else 0f) + chevronBounds)
        .roundToInt()
        .coerceAtLeast(32)

    val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cx = widthPx / 2f

    if (label != null) {
        val left = cx - pillWidth / 2f
        val top = borderPx
        val rect = RectF(left, top, left + pillWidth, top + pillHeight)
        val corner = 4f * density

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ObsidianColors.BgCanvas.copy(alpha = 0.92f).toArgb()
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorArgb
            strokeWidth = borderPx
            style = Paint.Style.STROKE
        }
        canvas.drawRoundRect(rect, corner, corner, bgPaint)
        canvas.drawRoundRect(rect, corner, corner, strokePaint)

        val baseline = rect.top + pillPadV - fontMetrics.ascent
        canvas.drawText(label, rect.left + pillPadH, baseline, textPaint)
    }

    val chevronCenterY = heightPx - chevronBounds / 2f
    canvas.save()
    canvas.translate(cx, chevronCenterY)
    canvas.rotate(Math.toDegrees(headingRadians).toFloat())

    val half = chevronSize / 2f
    val path = Path().apply {
        moveTo(0f, -half)
        lineTo(half, half)
        lineTo(0f, -half + chevronSize * 0.72f)
        lineTo(-half, half)
        close()
    }

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorArgb
        style = Paint.Style.FILL
    }
    val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ObsidianColors.BgCanvas.toArgb()
        strokeWidth = 1.6f * density
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    canvas.drawPath(path, fillPaint)
    canvas.drawPath(path, outlinePaint)
    canvas.restore()

    return BitmapDrawable(context.resources, bitmap)
}

/** Builds the cased Steel Blue street-route polylines matching Penpot page 04. */
fun addCasedRoutePolylines(mapView: MapView, points: List<GeoPoint>) {
    val density = mapView.context.resources.displayMetrics.density
    val casing = Polyline(mapView).apply {
        setPoints(points)
        outlinePaint.color = ObsidianColors.OperatorRouteCase.toArgb()
        outlinePaint.strokeWidth = 7f * density
        outlinePaint.strokeCap = Paint.Cap.ROUND
        outlinePaint.strokeJoin = Paint.Join.ROUND
        outlinePaint.isAntiAlias = true
        infoWindow = null
    }
    val inner = Polyline(mapView).apply {
        setPoints(points)
        outlinePaint.color = ObsidianColors.OperatorBusy.toArgb()
        outlinePaint.strokeWidth = 3.5f * density
        outlinePaint.strokeCap = Paint.Cap.ROUND
        outlinePaint.strokeJoin = Paint.Join.ROUND
        outlinePaint.isAntiAlias = true
        infoWindow = null
    }
    mapView.overlays.add(casing)
    mapView.overlays.add(inner)
}

/** Tile source matching AppConfig (`USE_STANDARD_OSM` vs CartoDB Dark Matter). */
fun dispatchTileSource(): ITileSource = if (AppConfig.useStandardOsm) {
    TileSourceFactory.MAPNIK
} else {
    XYTileSource(
        "CartoDBDarkMatter",
        0,
        19,
        256,
        ".png",
        arrayOf(
            "https://a.basemaps.cartocdn.com/dark_all/",
            "https://b.basemaps.cartocdn.com/dark_all/",
            "https://c.basemaps.cartocdn.com/dark_all/",
            "https://d.basemaps.cartocdn.com/dark_all/",
        ),
        "© OpenStreetMap / CARTO",
    )
}

/**
 * Computes compass bearing in radians between two coordinates so the operator
 * chevron points toward the incident.
 */
fun bearingRadians(from: GeoPoint, to: GeoPoint): Double {
    val lat1 = from.latitude * PI / 180.0
    val lat2 = to.latitude * PI / 180.0
    val dLon = (to.longitude - from.longitude) * PI / 180.0
    val y = sin(dLon) * cos(lat2)
    val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
    return atan2(y, x)
}

/**
 * Creates a lightweight clean L-shaped city route approximation when no OSRM
 * geometry is available yet, matching Penpot's orthogonal Alexandria grid look.
 */
fun orthogonalRoute(from: GeoPoint, to: GeoPoint): List<GeoPoint> {
    val corner = GeoPoint(from.latitude, to.longitude)
    return listOf(from, corner, to)
}
