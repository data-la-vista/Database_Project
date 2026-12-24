package com.example.dispatch_mobile.models

import com.example.dispatch_mobile.utils.Formatters
import org.json.JSONObject
import java.util.Date

/**
 * Parsed real-time WebSocket event pushed by the backend server.
 *
 * Supports the backend envelope:
 *   `{ "type": "INCIDENT_UPDATED", "payload": { ... }, "timestamp": "...Z" }`
 * as well as the original contract wrapper (`data`) and flat payloads:
 *   `{ "type": "incident_updated", "data": { ... } }`
 *   `{ "type": "incident_updated", "incidentId": 1042, ... }`
 */
data class WsEvent(
    val type: String,
    val payload: JSONObject,
    val raw: JSONObject,
    val timestamp: Date? = null,
) {
    val isAssignmentEvent: Boolean
        get() = type == ASSIGNMENT_CREATED || type == INCIDENT_ASSIGNED

    val assignmentId: Int?
        get() = payload.optNullableInt("assignmentId") ?: payload.optNullableInt("assignment_id")

    val incidentId: Int?
        get() = payload.optNullableInt("incidentId") ?: payload.optNullableInt("incident_id")

    val operatorId: Int?
        get() = payload.optNullableInt("operatorId")
            ?: payload.optNullableInt("operator_id")
            ?: payload.optNullableInt("operatorUserId")
            ?: payload.optNullableInt("operator_user_id")

    val citizenId: Int?
        get() = payload.optNullableInt("citizenId")
            ?: payload.optNullableInt("citizen_id")
            ?: payload.optNullableInt("citizenUserId")
            ?: payload.optNullableInt("citizen_user_id")

    val status: String?
        get() = payload.optNullableString("status")

    val severity: Int?
        get() = payload.optNullableInt("severity")

    val description: String?
        get() = payload.optNullableString("description")

    val onDuty: Boolean?
        get() = if (payload.has("onDuty") && !payload.isNull("onDuty")) {
            payload.opt("onDuty") as? Boolean
        } else {
            null
        }

    val operatorLatitude: Double?
        get() = payload.optNullableDouble("operatorLatitude")
            ?: payload.optNullableDouble("latitude")
            ?: payload.optNullableDouble("lat")

    val operatorLongitude: Double?
        get() = payload.optNullableDouble("operatorLongitude")
            ?: payload.optNullableDouble("longitude")
            ?: payload.optNullableDouble("lon")
            ?: payload.optNullableDouble("lng")

    companion object {
        // Event types emitted by the backend (normalized to lowercase):
        const val ASSIGNMENT_CREATED = "assignment_created"
        const val INCIDENT_UPDATED = "incident_updated"
        const val OPERATOR_LOCATION = "operator_location"
        const val OPERATOR_STATUS = "operator_status"

        // Original contract event names (kept for compatibility):
        const val INCIDENT_ASSIGNED = "incident_assigned"
        const val INCIDENT_CREATED = "incident_created"
        const val ASSIGNMENT_CLEARED = "assignment_cleared"

        fun tryParse(message: String?): WsEvent? {
            if (message.isNullOrBlank()) return null
            return try {
                val map = JSONObject(message)
                val rawType = map.optNullableString("type") ?: map.optNullableString("event")
                if (rawType.isNullOrBlank()) return null
                val data = map.optJSONObject("data") ?: map.optJSONObject("payload")
                val payload = data ?: map
                WsEvent(
                    type = rawType.trim().lowercase(),
                    payload = payload,
                    raw = map,
                    timestamp = Formatters.parseDateTime(map.optNullableString("timestamp")),
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}
