package com.example.dispatch_mobile

import com.example.dispatch_mobile.models.AuthSession
import com.example.dispatch_mobile.models.IncidentRecord
import com.example.dispatch_mobile.models.IncidentStatus
import com.example.dispatch_mobile.models.UserRole
import com.example.dispatch_mobile.models.WsEvent
import com.example.dispatch_mobile.theme.ObsidianColors
import com.example.dispatch_mobile.utils.Formatters
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsAndConfigTest {
    @Test
    fun parsesAuthSessionMatchingSpringBootAuthResponse() {
        val session = AuthSession.fromJson(
            JSONObject(
                """
                {
                  "token": "jwt.token.value",
                  "tokenType": "Bearer",
                  "expiresInMs": 86400000,
                  "user": {
                    "id": 1021,
                    "fullName": "Ananya Young",
                    "email": "ananya.young.1021@gmail.com",
                    "role": "CITIZEN"
                  }
                }
                """.trimIndent(),
            ),
        )

        assertEquals("jwt.token.value", session.token)
        assertEquals(1021, session.user.id)
        assertEquals(UserRole.CITIZEN, session.user.role)
    }

    @Test
    fun parsesIncidentRecordWithNestedAssignedOperatorSummary() {
        val record = IncidentRecord.fromJson(
            JSONObject(
                """
                {
                  "incidentId": 1042,
                  "citizenId": 1021,
                  "latitude": 31.2001,
                  "longitude": 29.9187,
                  "severity": 4,
                  "description": "Multi-vehicle collision near Stanley Bridge.",
                  "status": "ASSIGNED",
                  "createdAt": "2026-12-22T04:00:00",
                  "effectivePriority": 41.5,
                  "assignment": {
                    "assignmentId": 88,
                    "operatorId": 21,
                    "operatorName": "Lily Morgan",
                    "operatorStatus": "BUSY",
                    "operatorLatitude": 31.2030,
                    "operatorLongitude": 29.9200,
                    "assignedAt": "2026-12-22T04:00:12"
                  }
                }
                """.trimIndent(),
            ),
        )

        assertEquals(1042, record.incidentId)
        assertEquals(IncidentStatus.ASSIGNED, record.status)
        assertEquals(1, record.status.stepIndex)
        assertTrue(record.isActive)
        assertEquals(21, record.assignment?.operatorId)
    }

    @Test
    fun parsesWrappedAndFlatWsEventPayloads() {
        val wrapped = WsEvent.tryParse(
            """{"type":"incident_updated","data":{"incidentId":1042,"status":"ARRIVED"}}""",
        )
        assertNotNull(wrapped)
        assertEquals(WsEvent.INCIDENT_UPDATED, wrapped!!.type)
        assertEquals(1042, wrapped.incidentId)
        assertEquals("ARRIVED", wrapped.status)

        val flat = WsEvent.tryParse(
            """{"type":"operator_location","operatorId":21,"lat":31.201,"lon":29.919}""",
        )
        assertNotNull(flat)
        assertEquals(21, flat!!.operatorId)
        assertEquals(31.201, flat.operatorLatitude!!, 0.0001)
        assertEquals(29.919, flat.operatorLongitude!!, 0.0001)
    }

    @Test
    fun parsesBackendWsMessageShapesWithPayloadAndUserIds() {
        val assigned = WsEvent.tryParse(
            """{"type":"ASSIGNMENT_CREATED","payload":{"incidentId":1042,"operatorUserId":21,"citizenUserId":1021,"lat":31.2001,"lng":29.9187,"severity":4,"description":"Fire"},"timestamp":"2026-12-23T04:15:00Z"}""",
        )
        assertNotNull(assigned)
        assertEquals(WsEvent.ASSIGNMENT_CREATED, assigned!!.type)
        assertTrue(assigned.isAssignmentEvent)
        assertEquals(1042, assigned.incidentId)
        assertEquals(21, assigned.operatorId)
        assertEquals(1021, assigned.citizenId)
        assertEquals(31.2001, assigned.operatorLatitude!!, 0.0001)
        assertEquals(29.9187, assigned.operatorLongitude!!, 0.0001)
        assertEquals(4, assigned.severity)
        assertEquals("Fire", assigned.description)
        assertNotNull(assigned.timestamp)

        val updated = WsEvent.tryParse(
            """{"type":"INCIDENT_UPDATED","payload":{"incidentId":1042,"citizenUserId":1021,"operatorUserId":21,"status":"ARRIVED","lat":31.2001,"lng":29.9187,"severity":4},"timestamp":"2026-12-23T04:16:00Z"}""",
        )
        assertNotNull(updated)
        assertEquals(WsEvent.INCIDENT_UPDATED, updated!!.type)
        assertEquals(1042, updated.incidentId)
        assertEquals(21, updated.operatorId)
        assertEquals(1021, updated.citizenId)
        assertEquals("ARRIVED", updated.status)

        val location = WsEvent.tryParse(
            """{"type":"OPERATOR_LOCATION","payload":{"operatorUserId":21,"lat":31.2015,"lng":29.9195,"status":"BUSY"},"timestamp":"2026-12-23T04:16:03Z"}""",
        )
        assertNotNull(location)
        assertEquals(WsEvent.OPERATOR_LOCATION, location!!.type)
        assertEquals(21, location.operatorId)
        assertEquals(31.2015, location.operatorLatitude!!, 0.0001)
        assertEquals(29.9195, location.operatorLongitude!!, 0.0001)
        assertEquals("BUSY", location.status)

        val opStatus = WsEvent.tryParse(
            """{"type":"OPERATOR_STATUS","payload":{"operatorUserId":21,"onDuty":true,"status":"AVAILABLE"},"timestamp":"2026-12-23T04:14:00Z"}""",
        )
        assertNotNull(opStatus)
        assertEquals(WsEvent.OPERATOR_STATUS, opStatus!!.type)
        assertEquals(21, opStatus.operatorId)
        assertEquals(true, opStatus.onDuty)
        assertEquals("AVAILABLE", opStatus.status)
    }

    @Test
    fun returnsNullOnInvalidJson() {
        assertNull(WsEvent.tryParse("not-json"))
    }

    @Test
    fun formatsCoordinatesCodesInitialsAndDuration() {
        assertEquals("31.2001°N, 29.9187°E", Formatters.coords(31.2001, 29.9187))
        assertEquals("#0042", Formatters.incidentCode(42))
        assertEquals("OP-21", Formatters.operatorCode(21))
        assertEquals("LM", Formatters.initials("Lily Morgan"))
        assertEquals("01:34", Formatters.mmSs(94_000L))
        assertEquals("HIGH", ObsidianColors.severityLabel(4))
    }
}
