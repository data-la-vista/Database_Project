package com.example.dispatch_mobile.utils

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

/** Shared formatting helpers for telemetry displays (tabular monospace safe). */
object Formatters {
    fun coords(lat: Double, lon: Double): String {
        val ns = if (lat >= 0) "N" else "S"
        val ew = if (lon >= 0) "E" else "W"
        return String.format(Locale.US, "%.4f°%s, %.4f°%s", abs(lat), ns, abs(lon), ew)
    }

    /** Formats a duration in milliseconds as `MM:SS` (e.g. `00:34`, `04:12`). */
    fun mmSs(durationMs: Long): String {
        val totalSeconds = (durationMs / 1000L).coerceIn(0L, 359_999L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    fun distanceMeters(meters: Double): String {
        return if (meters < 1000.0) {
            "${meters.roundToInt()}m"
        } else {
            String.format(Locale.US, "%.2fkm", meters / 1000.0)
        }
    }

    fun incidentCode(id: Int): String = "#${id.toString().padStart(4, '0')}"

    fun operatorCode(id: Int): String = "OP-${id.toString().padStart(2, '0')}"

    fun shortDate(date: Date): String =
        SimpleDateFormat("dd MMM", Locale.US).format(date)

    fun initials(fullName: String): String {
        val parts = fullName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return "OP"
        if (parts.size == 1) {
            val single = parts.first().uppercase(Locale.US)
            return if (single.length >= 2) single.substring(0, 2) else single
        }
        return "${parts.first().first()}${parts.last().first()}".uppercase(Locale.US)
    }

    /** Parses ISO-8601 strings (with `Z`, numeric offset, or local naive format). */
    fun parseDateTime(value: Any?): Date? {
        val raw = (value as? String)?.trim().orEmpty()
        if (raw.isEmpty()) return null

        // Normalize fractional seconds to max 3 digits (milliseconds) for SimpleDateFormat.
        val normalized = normalizeIsoFractionalSeconds(raw)

        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX" to null,
            "yyyy-MM-dd'T'HH:mm:ssXXX" to null,
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'" to TimeZone.getTimeZone("UTC"),
            "yyyy-MM-dd'T'HH:mm:ss'Z'" to TimeZone.getTimeZone("UTC"),
            "yyyy-MM-dd'T'HH:mm:ss.SSS" to TimeZone.getDefault(),
            "yyyy-MM-dd'T'HH:mm:ss" to TimeZone.getDefault(),
            "yyyy-MM-dd HH:mm:ss" to TimeZone.getDefault(),
        )

        for ((pattern, tz) in patterns) {
            try {
                val parser = SimpleDateFormat(pattern, Locale.US)
                parser.isLenient = false
                if (tz != null) parser.timeZone = tz
                val parsed = parser.parse(normalized)
                if (parsed != null) return parsed
            } catch (_: Exception) {
                // Try next ISO variant.
            }
        }
        return null
    }

    private fun normalizeIsoFractionalSeconds(raw: String): String {
        val regex = Regex("""(\.\d+)""")
        return regex.replace(raw) { match ->
            val digits = match.value.drop(1)
            val millis = when {
                digits.length >= 3 -> digits.substring(0, 3)
                else -> digits.padEnd(3, '0')
            }
            ".$millis"
        }
    }
}
