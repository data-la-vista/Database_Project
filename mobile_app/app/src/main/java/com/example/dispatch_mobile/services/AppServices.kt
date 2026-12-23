package com.example.dispatch_mobile.services

import android.content.Context

/**
 * Lightweight service container shared across Citizen and Operator screens.
 */
class AppServices private constructor(
    val tokenStorage: TokenStorage,
    val apiClient: ApiClient,
    val wsClient: WsClient,
    val authService: AuthService,
    val incidentService: IncidentService,
    val operatorService: OperatorService,
    val locationService: LocationService,
    val routeService: RouteService,
) {
    fun dispose() {
        wsClient.dispose()
    }

    companion object {
        fun create(context: Context): AppServices {
            val appContext = context.applicationContext
            val tokenStorage = TokenStorage(appContext)
            val wsClient = WsClient()
            val apiClient = ApiClient(tokenStorage = tokenStorage)
            val authService = AuthService(
                apiClient = apiClient,
                tokenStorage = tokenStorage,
                wsClient = wsClient,
            )
            // Global 401 handler -> clears token, closes WS, returns to AuthScreen.
            apiClient.onUnauthorized = {
                authService.logout()
            }

            return AppServices(
                tokenStorage = tokenStorage,
                apiClient = apiClient,
                wsClient = wsClient,
                authService = authService,
                incidentService = IncidentService(apiClient),
                operatorService = OperatorService(apiClient),
                locationService = LocationService(appContext),
                routeService = RouteService(),
            )
        }
    }
}
