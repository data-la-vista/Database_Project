package com.example.dispatch_mobile.services

import com.example.dispatch_mobile.config.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/** Clean exception matching the Spring Boot `ApiErrorResponse` JSON contract. */
class ApiException(
    override val message: String,
    val statusCode: Int? = null,
    val code: String? = null,
    val fieldErrors: Map<String, String>? = null,
) : Exception(message) {
    val isUnauthorized: Boolean get() = statusCode == 401
    val isConflict: Boolean get() = statusCode == 409
    val isForbidden: Boolean get() = statusCode == 403

    override fun toString(): String = message

    companion object {
        fun fromHttpResponse(statusCode: Int, rawBody: String): ApiException {
            try {
                if (rawBody.isNotBlank()) {
                    val map = JSONObject(rawBody)
                    val rawMsg = if (map.has("message") && !map.isNull("message")) {
                        map.optString("message")
                    } else {
                        null
                    }
                    val rawCode = if (map.has("code") && !map.isNull("code")) {
                        map.optString("code")
                    } else {
                        null
                    }
                    val fieldsObj = map.optJSONObject("fieldErrors")
                    val parsedFields = fieldsObj?.let { obj ->
                        buildMap {
                            val keys = obj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                put(k, obj.opt(k)?.toString().orEmpty())
                            }
                        }
                    }

                    var message = if (!rawMsg.isNullOrBlank()) {
                        rawMsg.trim()
                    } else {
                        "Request failed (HTTP $statusCode)."
                    }

                    if (!parsedFields.isNullOrEmpty()) {
                        val detail = parsedFields.entries.joinToString(" • ") { "${it.key}: ${it.value}" }
                        message = "$message ($detail)"
                    }

                    return ApiException(
                        message = message,
                        statusCode = statusCode,
                        code = rawCode,
                        fieldErrors = parsedFields,
                    )
                }
            } catch (_: Exception) {
                // Non-JSON error body; fall through to generic message.
            }
            return ApiException(
                message = "Request failed (HTTP $statusCode).",
                statusCode = statusCode,
            )
        }

        fun fromThrowable(error: Throwable, baseUrl: String): ApiException = when (error) {
            is ApiException -> error
            is SocketTimeoutException -> ApiException(
                message = "Server timed out at $baseUrl. Check Wi-Fi / LAN IP.",
                code = "TIMEOUT",
            )
            is ConnectException -> ApiException(
                message = "Cannot reach dispatch server ($baseUrl). Verify it is running on the same LAN.",
                code = "CONNECTION_ERROR",
            )
            is IOException -> ApiException(
                message = "Cannot reach dispatch server ($baseUrl). Verify it is running on the same LAN.",
                code = "CONNECTION_ERROR",
            )
            else -> ApiException(
                message = error.message ?: "Unexpected network error.",
                code = "NETWORK_ERROR",
            )
        }
    }
}

/**
 * Single shared HTTP client used by both Citizen and Operator screens.
 *
 * Automatically attaches `Authorization: Bearer <JWT>` from [TokenStorage],
 * maps Spring Boot errors to [ApiException], and invokes [onUnauthorized]
 * on HTTP 401 so the app redirects back to Login.
 */
class ApiClient(
    private val tokenStorage: TokenStorage,
    private val baseUrl: String = AppConfig.apiBaseUrl,
    var onUnauthorized: (() -> Unit)? = null,
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(AppConfig.CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(AppConfig.RECEIVE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(AppConfig.CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    suspend fun get(
        path: String,
        queryParameters: Map<String, String>? = null,
    ): String = execute(
        method = "GET",
        path = path,
        body = null,
        queryParameters = queryParameters,
    )

    suspend fun post(
        path: String,
        data: JSONObject? = null,
        queryParameters: Map<String, String>? = null,
    ): String = execute(
        method = "POST",
        path = path,
        body = data?.toString().orEmpty(),
        queryParameters = queryParameters,
    )

    private suspend fun execute(
        method: String,
        path: String,
        body: String?,
        queryParameters: Map<String, String>?,
    ): String = withContext(Dispatchers.IO) {
        val urlBuilder = (baseUrl.trimEnd('/') + path).toHttpUrlOrNull()?.newBuilder()
            ?: throw ApiException(message = "Invalid API URL: $baseUrl$path", code = "INVALID_URL")
        queryParameters?.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }

        val requestBuilder = Request.Builder()
            .url(urlBuilder.build())
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")

        val isPublicAuth = path.startsWith("/api/auth/")
        if (!isPublicAuth) {
            val token = tokenStorage.readToken()
            if (!token.isNullOrEmpty()) {
                requestBuilder.header("Authorization", "Bearer $token")
            }
        }

        when (method) {
            "GET" -> requestBuilder.get()
            "POST" -> requestBuilder.post((body ?: "").toRequestBody(jsonMediaType))
            else -> throw IllegalArgumentException("Unsupported method: $method")
        }

        try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    if (response.code == 401 && !isPublicAuth) {
                        onUnauthorized?.invoke()
                    }
                    throw ApiException.fromHttpResponse(response.code, rawBody)
                }
                rawBody
            }
        } catch (e: Throwable) {
            throw ApiException.fromThrowable(e, baseUrl)
        }
    }
}
