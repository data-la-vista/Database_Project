package com.example.dispatch_mobile.services

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.CancellationSignal
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.osmdroid.util.GeoPoint
import kotlin.coroutines.resume

data class LocationResult(
    val point: GeoPoint,
    val isLiveGps: Boolean,
    val errorMessage: String? = null,
    val permissionDeniedForever: Boolean = false,
)

/** Runtime GPS permission + single-fix helper shared by Citizen & Operator. */
class LocationService(private val context: Context) {
    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun isLocationServiceEnabled(): Boolean {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return false
        return LocationManagerCompat.isLocationEnabled(manager)
    }

    /**
     * Fetches the device's current GPS fix.
     * Never throws — returns a [LocationResult] with actionable error info
     * so the UI can show a clean retry banner and still let citizens drag the map pin.
     */
    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(
        fallback: GeoPoint,
        permissionDeniedForever: Boolean = false,
    ): LocationResult {
        return try {
            if (!isLocationServiceEnabled()) {
                return LocationResult(
                    point = fallback,
                    isLiveGps = false,
                    errorMessage = "GPS is turned off. Enable location or drag the map pin.",
                )
            }

            if (!hasLocationPermission()) {
                return if (permissionDeniedForever) {
                    LocationResult(
                        point = fallback,
                        isLiveGps = false,
                        permissionDeniedForever = true,
                        errorMessage = "Location access permanently denied. Enable in Settings or drag the map pin.",
                    )
                } else {
                    LocationResult(
                        point = fallback,
                        isLiveGps = false,
                        errorMessage = "Location permission denied. Tap Retry or adjust the map pin manually.",
                    )
                }
            }

            val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: return fallbackError(fallback)

            val location = withTimeoutOrNull(8_000L) {
                requestSingleFix(manager)
            } ?: getBestLastKnownLocation(manager)

            if (location != null) {
                LocationResult(
                    point = GeoPoint(location.latitude, location.longitude),
                    isLiveGps = true,
                )
            } else {
                fallbackError(fallback)
            }
        } catch (_: Exception) {
            fallbackError(fallback)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleFix(manager: LocationManager): Location? {
        val provider = when {
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> return null
        }

        return suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(
                    manager,
                    provider,
                    signal,
                    ContextCompat.getMainExecutor(context),
                ) { location ->
                    if (cont.isActive) cont.resume(location)
                }
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun getBestLastKnownLocation(manager: LocationManager): Location? {
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )
        return providers.mapNotNull { provider ->
            try {
                manager.getLastKnownLocation(provider)
            } catch (_: Exception) {
                null
            }
        }.minByOrNull { if (it.hasAccuracy()) it.accuracy else Float.MAX_VALUE }
    }

    private fun fallbackError(fallback: GeoPoint) = LocationResult(
        point = fallback,
        isLiveGps = false,
        errorMessage = "Could not acquire GPS fix. Using Alexandria center — drag pin to adjust.",
    )

    /**
     * Streams live GPS fixes as a cold [Flow] every [intervalMs] milliseconds (default 2.5s).
     *
     * Lifecycle-safe: when the collector's coroutine is cancelled (off-duty, backgrounded, or
     * screen disposed), [awaitClose] immediately removes the [LocationListener] so no GPS
     * callbacks or Activity references leak.
     */
    @SuppressLint("MissingPermission")
    fun locationUpdatesFlow(
        intervalMs: Long = 2_500L,
        fallback: GeoPoint,
    ): Flow<LocationResult> = callbackFlow {
        val safeInterval = intervalMs.coerceAtLeast(1_500L)
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

        var latestPoint: GeoPoint = fallback
        var latestFixAtMs = 0L

        val listener = LocationListener { location ->
            latestPoint = GeoPoint(location.latitude, location.longitude)
            latestFixAtMs = System.currentTimeMillis()
            trySend(LocationResult(point = latestPoint, isLiveGps = true))
        }

        var listenerRegistered = false
        if (manager != null && hasLocationPermission() && isLocationServiceEnabled()) {
            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
            ).filter { provider ->
                try {
                    manager.isProviderEnabled(provider)
                } catch (_: Exception) {
                    false
                }
            }

            providers.forEach { provider ->
                try {
                    manager.requestLocationUpdates(
                        provider,
                        safeInterval,
                        0f,
                        listener,
                        Looper.getMainLooper(),
                    )
                    listenerRegistered = true
                } catch (_: Exception) {
                    // Ignore unavailable provider and rely on ticker fallback below.
                }
            }
        }

        // Periodic heartbeat ticker ensures 2-3s cadence even when stationary or on an emulator.
        val tickerJob = launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                if (now - latestFixAtMs >= safeInterval - 300L) {
                    val result = getCurrentLocation(fallback = latestPoint)
                    if (result.isLiveGps) {
                        latestPoint = result.point
                    }
                    latestFixAtMs = System.currentTimeMillis()
                    trySend(result)
                }
                delay(safeInterval)
            }
        }

        awaitClose {
            tickerJob.cancel()
            if (listenerRegistered && manager != null) {
                try {
                    manager.removeUpdates(listener)
                } catch (_: Exception) {
                    // Ignore cleanup error if system service already detached.
                }
            }
        }
    }

    /** Opens OS app settings when permission was permanently denied. */
    fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
