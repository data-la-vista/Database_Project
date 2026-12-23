package com.example.dispatch_mobile.services

import com.example.dispatch_mobile.models.ActiveAssignmentResponse
import com.example.dispatch_mobile.models.AssignmentActionResponse
import com.example.dispatch_mobile.models.DutyStatusResponse
import com.example.dispatch_mobile.models.LocationUpdateResponse
import org.json.JSONObject

/**
 * Operator REST operations backed by `OperatorController.java`.
 *
 * Shared plumbing so Operator screens only need to be built in
 * `screens/operator/` and wired here.
 */
class OperatorService(private val apiClient: ApiClient) {
    /** `POST /api/operators/duty/on` */
    suspend fun goOnDuty(
        latitude: Double? = null,
        longitude: Double? = null,
    ): DutyStatusResponse {
        val body = if (latitude != null && longitude != null) {
            JSONObject().apply {
                put("latitude", latitude)
                put("longitude", longitude)
            }
        } else {
            null
        }
        val raw = apiClient.post("/api/operators/duty/on", data = body)
        return DutyStatusResponse.fromJson(JSONObject(raw))
    }

    /** `POST /api/operators/duty/off` (returns HTTP 409 if on an active mission). */
    suspend fun goOffDuty(): DutyStatusResponse {
        val raw = apiClient.post("/api/operators/duty/off")
        return DutyStatusResponse.fromJson(JSONObject(raw))
    }

    /** `POST /api/operators/location` (high-frequency GPS ping every 2–3s). */
    suspend fun updateLocation(
        latitude: Double,
        longitude: Double,
    ): LocationUpdateResponse {
        val body = JSONObject().apply {
            put("latitude", latitude)
            put("longitude", longitude)
        }
        val raw = apiClient.post("/api/operators/location", data = body)
        return LocationUpdateResponse.fromJson(JSONObject(raw))
    }

    /** `GET /api/operators/me/assignment` */
    suspend fun getMyAssignment(): ActiveAssignmentResponse? {
        return try {
            val raw = apiClient.get("/api/operators/me/assignment")
            if (raw.isBlank()) return null
            ActiveAssignmentResponse.fromJson(JSONObject(raw))
        } catch (e: ApiException) {
            // The server answers 404 when the operator has no active mission.
            if (e.statusCode == 404) null else throw e
        }
    }

    /** `POST /api/assignments/{id}/arrive` */
    suspend fun markArrived(assignmentId: Int): AssignmentActionResponse {
        val raw = apiClient.post("/api/assignments/$assignmentId/arrive")
        return AssignmentActionResponse.fromJson(JSONObject(raw))
    }

    /** `POST /api/assignments/{id}/resolve` */
    suspend fun markResolved(assignmentId: Int): AssignmentActionResponse {
        val raw = apiClient.post("/api/assignments/$assignmentId/resolve")
        return AssignmentActionResponse.fromJson(JSONObject(raw))
    }
}
