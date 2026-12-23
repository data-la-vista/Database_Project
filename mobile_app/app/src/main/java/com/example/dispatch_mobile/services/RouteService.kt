package com.example.dispatch_mobile.services

import com.example.dispatch_mobile.config.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.util.concurrent.TimeUnit

/** Real street routes from the public OSRM demo server. */
class RouteService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    /** Returns the route's street coordinates, or null if routing failed. */
    suspend fun fetch(from: GeoPoint, to: GeoPoint): List<GeoPoint>? =
        withContext(Dispatchers.IO) {
            try {
                val url = "https://router.project-osrm.org/route/v1/driving/" +
                    "${from.longitude},${from.latitude};${to.longitude},${to.latitude}" +
                    "?overview=full&geometries=geojson"
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", AppConfig.MAP_USER_AGENT)
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext null
                    val raw = response.body?.string().orEmpty()
                    if (raw.isBlank()) return@withContext null
                    val json = JSONObject(raw)
                    val routes = json.getJSONArray("routes")
                    if (routes.length() == 0) return@withContext null
                    val coords = routes
                        .getJSONObject(0)
                        .getJSONObject("geometry")
                        .getJSONArray("coordinates")
                    buildList(coords.length()) {
                        for (i in 0 until coords.length()) {
                            val pair = coords.getJSONArray(i)
                            add(GeoPoint(pair.getDouble(1), pair.getDouble(0)))
                        }
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
}
