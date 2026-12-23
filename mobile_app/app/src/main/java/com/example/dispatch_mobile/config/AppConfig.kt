package com.example.dispatch_mobile.config

import com.example.dispatch_mobile.BuildConfig
import org.osmdroid.util.GeoPoint

/**
 * Central configuration for the Rapid Response Dispatch mobile app.
 *
 * Override at build/run time without editing source files:
 *   sh gradlew installDebug -PAPI_BASE_URL=http://192.168.1.42:8080 \
 *                           -PWS_URL=ws://192.168.1.42:8080/ws \
 *                           -PUSE_MOCK_WS=false
 */
object AppConfig {
    /**
     * Base URL of the Spring Boot REST API (Android-only).
     * - Android emulator -> http://10.0.2.2:8080
     * - Physical phone   -> http://<YOUR_LAPTOP_LAN_IP>:8080
     */
    val apiBaseUrl: String = BuildConfig.API_BASE_URL

    /**
     * WebSocket endpoint. Token is appended as `?token=<JWT>` by [WsClient].
     * Derived from [apiBaseUrl] unless `WS_URL` is given.
     */
    private val wsOverride: String = BuildConfig.WS_URL

    val wsUrl: String
        get() = if (wsOverride.isNotBlank()) {
            wsOverride
        } else {
            val base = if (apiBaseUrl.startsWith("http")) {
                "ws" + apiBaseUrl.removePrefix("http")
            } else {
                apiBaseUrl
            }
            "$base/ws"
        }

    /**
     * When true, [WsClient] won't fail if the server WS isn't live yet and
     * Citizen Live Tracker falls back cleanly to REST polling.
     */
    val useMockWs: Boolean = BuildConfig.USE_MOCK_WS

    /** Fallback polling interval for Citizen Live Tracker when WS is disconnected. */
    const val TRACKER_POLL_INTERVAL_MS: Long = 4_000L

    /** Auto-reconnect delay for [WsClient]. */
    const val WS_RECONNECT_DELAY_MS: Long = 3_000L

    /** HTTP timeouts (seconds). */
    const val CONNECT_TIMEOUT_SECONDS: Long = 10L
    const val RECEIVE_TIMEOUT_SECONDS: Long = 12L

    /**
     * Default map center — Alexandria (Stanley Bridge / Corniche area, 2x2 km sim).
     * Matches Penpot prototype (`31.2001°N, 29.9187°E`).
     */
    val defaultCenter: GeoPoint = GeoPoint(31.2001, 29.9187)
    const val DEFAULT_ZOOM: Double = 15.0

    /**
     * Map tiles:
     * Controlled by `-PUSE_STANDARD_OSM=true|false` (defaults to true, matching current config).
     * False uses CartoDB Dark Matter (Penpot page 04: "OSM DARK MATTER").
     */
    val useStandardOsm: Boolean = BuildConfig.USE_STANDARD_OSM

    const val DARK_MATTER_TILE_URL: String =
        "https://basemaps.cartocdn.com/dark_all/{z}/{x}/{y}.png"
    const val STANDARD_OSM_TILE_URL: String =
        "https://tile.openstreetmap.org/{z}/{x}/{y}.png"

    val mapTileUrl: String
        get() = if (useStandardOsm) STANDARD_OSM_TILE_URL else DARK_MATTER_TILE_URL

    /** User-Agent required by OpenStreetMap tile usage policy. */
    const val MAP_USER_AGENT: String = "AlexU-RapidDispatch-Mobile/1.0"
}
