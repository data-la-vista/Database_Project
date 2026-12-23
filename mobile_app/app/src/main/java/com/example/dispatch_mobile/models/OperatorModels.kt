package com.example.dispatch_mobile.models

import com.example.dispatch_mobile.utils.Formatters
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.util.Date

/**
 * Operator DTOs mirroring Spring Boot `OperatorDtos.java`.
 * Provided so Operator screens can be built immediately on top of shared services.
 */
data class DutyStatusResponse(
    val operatorId: Int,
    val status: String,
    val assignmentsTriggered: Int,
) {
    companion object {
        fun fromJson(json: JSONObject): DutyStatusResponse = DutyStatusResponse(
            operatorId = json.getInt("operatorId"),
            status = json.optNullableString("status") ?: "OFF_DUTY",
            assignmentsTriggered = json.optNullableInt("assignmentsTriggered") ?: 0,
        )
    }
}

data class LocationUpdateResponse(
    val operatorId: Int,
    val latitude: Double,
    val longitude: Double,
    val message: String,
) {
    companion object {
        fun fromJson(json: JSONObject): LocationUpdateResponse = LocationUpdateResponse(
            operatorId = json.getInt("operatorId"),
            latitude = json.getDouble("latitude"),
            longitude = json.getDouble("longitude"),
            message = json.optNullableString("message") ?: "Location updated",
        )
    }
}

data class ActiveAssignmentResponse(
    val assignmentId: Int,
    val operatorId: Int,
    val incidentId: Int,
    val incidentStatus: IncidentStatus,
    val severity: Int,
    val description: String,
    val incidentLatitude: Double,
    val incidentLongitude: Double,
    val effectivePriority: Double,
    val incidentCreatedAt: Date? = null,
    val assignedAt: Date? = null,
    val arrivedAt: Date? = null,
) {
    val incidentLocation: GeoPoint
        get() = GeoPoint(incidentLatitude, incidentLongitude)

    companion object {
        fun fromJson(json: JSONObject): ActiveAssignmentResponse = ActiveAssignmentResponse(
            assignmentId = json.getInt("assignmentId"),
            operatorId = json.getInt("operatorId"),
            incidentId = json.getInt("incidentId"),
            incidentStatus = IncidentStatus.fromWire(json.optNullableString("incidentStatus")),
            severity = json.getInt("severity").coerceIn(1, 5),
            description = json.optNullableString("description").orEmpty(),
            incidentLatitude = json.getDouble("incidentLatitude"),
            incidentLongitude = json.getDouble("incidentLongitude"),
            effectivePriority = json.optNullableDouble("effectivePriority") ?: 0.0,
            incidentCreatedAt = Formatters.parseDateTime(json.optNullableString("incidentCreatedAt")),
            assignedAt = Formatters.parseDateTime(json.optNullableString("assignedAt")),
            arrivedAt = Formatters.parseDateTime(json.optNullableString("arrivedAt")),
        )
    }
}

data class AssignmentActionResponse(
    val assignmentId: Int,
    val incidentId: Int,
    val operatorId: Int,
    val incidentStatus: IncidentStatus,
    val operatorStatus: String,
    val nextAssignmentsTriggered: Int,
) {
    companion object {
        fun fromJson(json: JSONObject): AssignmentActionResponse = AssignmentActionResponse(
            assignmentId = json.getInt("assignmentId"),
            incidentId = json.getInt("incidentId"),
            operatorId = json.getInt("operatorId"),
            incidentStatus = IncidentStatus.fromWire(json.optNullableString("incidentStatus")),
            operatorStatus = json.optNullableString("operatorStatus") ?: "AVAILABLE",
            nextAssignmentsTriggered = json.optNullableInt("nextAssignmentsTriggered") ?: 0,
        )
    }
}
