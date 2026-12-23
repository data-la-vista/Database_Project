package com.example.dispatch_mobile.services

import com.example.dispatch_mobile.models.CreateIncidentPayload
import com.example.dispatch_mobile.models.IncidentRecord
import org.json.JSONArray
import org.json.JSONObject

/** Citizen REST operations backed by `IncidentController.java`. */
class IncidentService(private val apiClient: ApiClient) {
    /** `POST /api/incidents` — creates incident and triggers immediate server assignment. */
    suspend fun reportIncident(payload: CreateIncidentPayload): IncidentRecord {
        val raw = apiClient.post("/api/incidents", data = payload.toJson())
        return IncidentRecord.fromJson(JSONObject(raw))
    }

    /** `GET /api/incidents/mine` — lists all incidents reported by the signed-in citizen. */
    suspend fun getMyIncidents(): List<IncidentRecord> {
        val raw = apiClient.get("/api/incidents/mine")
        if (raw.isBlank()) return emptyList()
        val array = JSONArray(raw)
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                add(IncidentRecord.fromJson(obj))
            }
        }
    }

    /** `GET /api/incidents/{id}` — fetches latest status & assigned operator location. */
    suspend fun getIncidentById(incidentId: Int): IncidentRecord {
        val raw = apiClient.get("/api/incidents/$incidentId")
        return IncidentRecord.fromJson(JSONObject(raw))
    }
}
