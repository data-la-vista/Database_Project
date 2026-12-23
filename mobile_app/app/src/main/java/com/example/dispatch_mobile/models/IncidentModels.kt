package com.example.dispatch_mobile.models

import com.example.dispatch_mobile.utils.Formatters
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.util.Date

enum class IncidentStatus(val wireValue: String) {
    PENDING("PENDING"),
    ASSIGNED("ASSIGNED"),
    ARRIVED("ARRIVED"),
    RESOLVED("RESOLVED");

    val isActive: Boolean
        get() = this != RESOLVED

    val stepIndex: Int
        get() = when (this) {
            PENDING -> 0
            ASSIGNED -> 1
            ARRIVED -> 2
            RESOLVED -> 3
        }

    companion object {
        fun fromWire(value: String?): IncidentStatus = when (value?.uppercase()) {
            "ASSIGNED" -> ASSIGNED
            "ARRIVED" -> ARRIVED
            "RESOLVED" -> RESOLVED
            "PENDING" -> PENDING
            else -> PENDING
        }
    }
}

data class AssignedOperatorSummary(
    val assignmentId: Int,
    val operatorId: Int,
    val operatorName: String,
    val operatorStatus: String,
    val operatorLatitude: Double? = null,
    val operatorLongitude: Double? = null,
    val assignedAt: Date? = null,
    val arrivedAt: Date? = null,
    val resolvedAt: Date? = null,
) {
    val location: GeoPoint?
        get() {
            val lat = operatorLatitude ?: return null
            val lon = operatorLongitude ?: return null
            return GeoPoint(lat, lon)
        }

    companion object {
        fun fromJson(json: JSONObject): AssignedOperatorSummary = AssignedOperatorSummary(
            assignmentId = json.getInt("assignmentId"),
            operatorId = json.getInt("operatorId"),
            operatorName = json.optString("operatorName", "Response Unit")
                .takeIf { it.isNotEmpty() && it != "null" } ?: "Response Unit",
            operatorStatus = json.optString("operatorStatus", "BUSY")
                .takeIf { it.isNotEmpty() && it != "null" } ?: "BUSY",
            operatorLatitude = json.optNullableDouble("operatorLatitude"),
            operatorLongitude = json.optNullableDouble("operatorLongitude"),
            assignedAt = Formatters.parseDateTime(json.optNullableString("assignedAt")),
            arrivedAt = Formatters.parseDateTime(json.optNullableString("arrivedAt")),
            resolvedAt = Formatters.parseDateTime(json.optNullableString("resolvedAt")),
        )
    }
}

data class IncidentRecord(
    val incidentId: Int,
    val citizenId: Int,
    val latitude: Double,
    val longitude: Double,
    val severity: Int,
    val description: String,
    val status: IncidentStatus,
    val effectivePriority: Double,
    val createdAt: Date? = null,
    val virtualCreatedAt: Date? = null,
    val assignment: AssignedOperatorSummary? = null,
) {
    val location: GeoPoint
        get() = GeoPoint(latitude, longitude)

    val isActive: Boolean
        get() = status.isActive

    val responseDurationMs: Long?
        get() {
            val start = createdAt ?: return null
            val end = assignment?.arrivedAt ?: assignment?.resolvedAt ?: return null
            return (end.time - start.time).coerceAtLeast(0L)
        }

    companion object {
        fun fromJson(json: JSONObject): IncidentRecord {
            val assignmentObj = json.optJSONObject("assignment")
            return IncidentRecord(
                incidentId = json.getInt("incidentId"),
                citizenId = json.getInt("citizenId"),
                latitude = json.getDouble("latitude"),
                longitude = json.getDouble("longitude"),
                severity = json.getInt("severity").coerceIn(1, 5),
                description = json.optString("description", "")
                    .takeUnless { it == "null" }.orEmpty(),
                status = IncidentStatus.fromWire(json.optNullableString("status")),
                effectivePriority = json.optNullableDouble("effectivePriority") ?: 0.0,
                createdAt = Formatters.parseDateTime(json.optNullableString("createdAt")),
                virtualCreatedAt = Formatters.parseDateTime(json.optNullableString("virtualCreatedAt")),
                assignment = assignmentObj?.let { AssignedOperatorSummary.fromJson(it) },
            )
        }
    }
}

data class CreateIncidentPayload(
    val latitude: Double,
    val longitude: Double,
    val severity: Int,
    val description: String,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("latitude", latitude)
        put("longitude", longitude)
        put("severity", severity)
        put("description", description.trim())
    }
}

internal fun JSONObject.optNullableString(key: String): String? =
    if (has(key) && !isNull(key)) optString(key) else null

internal fun JSONObject.optNullableDouble(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    val value: Any? = opt(key)
    return when (value) {
        is Number -> value.toDouble()
        is String -> value.toDoubleOrNull()
        else -> null
    }
}

internal fun JSONObject.optNullableInt(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    val value: Any? = opt(key)
    return when (value) {
        is Number -> value.toInt()
        is String -> value.toIntOrNull()
        else -> null
    }
}
