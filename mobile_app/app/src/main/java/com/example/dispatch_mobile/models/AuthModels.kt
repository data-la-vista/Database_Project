package com.example.dispatch_mobile.models

import org.json.JSONObject

enum class UserRole(val wireValue: String) {
    CITIZEN("CITIZEN"),
    OPERATOR("OPERATOR"),
    ADMIN("ADMIN");

    companion object {
        fun fromWire(value: String?): UserRole = when (value?.uppercase()) {
            "OPERATOR" -> OPERATOR
            "ADMIN" -> ADMIN
            "CITIZEN" -> CITIZEN
            else -> CITIZEN
        }
    }
}

data class UserSummary(
    val id: Int,
    val fullName: String,
    val email: String,
    val role: UserRole,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("fullName", fullName)
        put("email", email)
        put("role", role.wireValue)
    }

    companion object {
        fun fromJson(json: JSONObject): UserSummary = UserSummary(
            id = json.getInt("id"),
            fullName = json.optString("fullName", ""),
            email = json.optString("email", ""),
            role = UserRole.fromWire(json.optNullableString("role")),
        )
    }
}

data class AuthSession(
    val token: String,
    val user: UserSummary,
    val tokenType: String = "Bearer",
    val expiresInMs: Int? = null,
) {
    companion object {
        fun fromJson(json: JSONObject): AuthSession = AuthSession(
            token = json.getString("token"),
            tokenType = json.optString("tokenType", "Bearer").ifEmpty { "Bearer" },
            expiresInMs = if (json.has("expiresInMs") && !json.isNull("expiresInMs")) {
                json.optInt("expiresInMs")
            } else {
                null
            },
            user = UserSummary.fromJson(json.getJSONObject("user")),
        )
    }
}

data class SignupPayload(
    val fullName: String,
    val email: String,
    val password: String,
    val role: UserRole,
    val phoneNumber: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("fullName", fullName.trim())
        put("email", email.trim())
        put("password", password)
        put("role", role.wireValue)
        val trimmedPhone = phoneNumber?.trim().orEmpty()
        if (trimmedPhone.isNotEmpty()) {
            put("phoneNumber", trimmedPhone)
        }
    }
}

data class LoginPayload(
    val email: String,
    val password: String,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("email", email.trim())
        put("password", password)
    }
}
