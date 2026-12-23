package com.example.dispatch_mobile.services

import com.example.dispatch_mobile.models.AuthSession
import com.example.dispatch_mobile.models.LoginPayload
import com.example.dispatch_mobile.models.SignupPayload
import com.example.dispatch_mobile.models.UserRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Manages login, signup, session persistence, logout, and WS lifecycle. */
class AuthService(
    private val apiClient: ApiClient,
    private val tokenStorage: TokenStorage,
    private val wsClient: WsClient,
) {
    private val _sessionFlow = MutableStateFlow<AuthSession?>(null)
    val sessionFlow: StateFlow<AuthSession?> = _sessionFlow.asStateFlow()

    val currentSession: AuthSession?
        get() = _sessionFlow.value

    suspend fun restoreSession(): AuthSession? {
        val stored = withContext(Dispatchers.IO) {
            try {
                tokenStorage.readSession()
            } catch (_: Exception) {
                null // Unreadable storage: show Login instead of hanging.
            }
        }
        _sessionFlow.value = stored
        if (stored != null && stored.user.role != UserRole.ADMIN) {
            // Non-blocking WS connect; Citizen Tracker gracefully falls back to REST polling.
            wsClient.connect(stored.token)
        }
        return stored
    }

    suspend fun login(payload: LoginPayload): AuthSession {
        val raw = apiClient.post("/api/auth/login", data = payload.toJson())
        val session = AuthSession.fromJson(JSONObject(raw))
        persistAndActivate(session)
        return session
    }

    suspend fun signup(payload: SignupPayload): AuthSession {
        if (payload.role == UserRole.ADMIN) {
            throw ApiException(
                message = "Admin accounts are pre-provisioned and cannot be registered.",
                statusCode = 403,
                code = "ADMIN_SIGNUP_FORBIDDEN",
            )
        }
        val raw = apiClient.post("/api/auth/signup", data = payload.toJson())
        val session = AuthSession.fromJson(JSONObject(raw))
        persistAndActivate(session)
        return session
    }

    private suspend fun persistAndActivate(session: AuthSession) {
        withContext(Dispatchers.IO) {
            tokenStorage.saveSession(session)
        }
        _sessionFlow.value = session
        if (session.user.role != UserRole.ADMIN) {
            wsClient.connect(session.token)
        }
    }

    fun logout() {
        wsClient.disconnect()
        tokenStorage.clear()
        _sessionFlow.value = null
    }
}
