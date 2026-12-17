package com.squadchat.app.data.supabase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Error returned by Supabase (PostgREST, Auth or Realtime). */
class SupabaseException(
    val httpCode: Int,
    val errorCode: String?,
    override val message: String,
) : Exception(message)

/**
 * Small HTTP layer for Supabase REST and Auth.
 *
 * Uses one shared OkHttp client (the same client also opens the Realtime
 * WebSocket). Only the publishable key is sent from the app.
 */
class SupabaseHttp(baseUrl: String, private val apiKey: String) {

    private val base = baseUrl.trim().trimEnd('/')

    val restUrl: String = "$base/rest/v1"
    val authUrl: String = "$base/auth/v1"

    val realtimeUrl: String = buildString {
        val wsBase = when {
            base.startsWith("https://") -> "wss://" + base.removePrefix("https://")
            base.startsWith("http://") -> "ws://" + base.removePrefix("http://")
            else -> base
        }
        append(wsBase)
        append("/realtime/v1/websocket?apikey=")
        append(urlEncode(apiKey))
        append("&vsn=1.0.0")
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /**
     * Run one request. When [accessToken] is null the publishable key is used
     * as the bearer token (Auth endpoints and the anon role).
     */
    suspend fun request(
        method: String,
        url: String,
        accessToken: String? = null,
        body: JSONObject? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): Response = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(url)
            .header("apikey", apiKey)
            .header("Accept", "application/json")
        builder.header("Authorization", "Bearer ${accessToken ?: apiKey}")
        for ((key, value) in extraHeaders) builder.header(key, value)

        val payload = body?.toString()?.toRequestBody(JSON_TYPE)
        when (method.uppercase()) {
            "GET" -> builder.get()
            "POST" -> builder.post(payload ?: "{}".toRequestBody(JSON_TYPE))
            "PATCH" -> builder.patch(payload ?: "{}".toRequestBody(JSON_TYPE))
            "DELETE" -> builder.delete()
            else -> builder.method(method.uppercase(), payload)
        }
        client.newCall(builder.build()).execute()
    }

    /** Read the error body into a [SupabaseException]. */
    fun errorFrom(response: Response, bodyText: String): SupabaseException {
        var message: String? = null
        var errorCode: String? = null
        try {
            val obj = JSONObject(bodyText)
            message = firstNonBlank(
                obj.stringOrNull("message"),
                obj.stringOrNull("msg"),
                obj.stringOrNull("error_description"),
                obj.stringOrNull("error"),
            )
            errorCode = firstNonBlank(
                obj.stringOrNull("error_code"),
                obj.stringOrNull("code"),
            )
        } catch (_: Exception) {
            // Not JSON; keep the generic message.
        }
        return SupabaseException(
            httpCode = response.code,
            errorCode = errorCode,
            message = message ?: "Server error (${response.code})",
        )
    }

    companion object {
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

        fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")

        fun firstNonBlank(vararg values: String?): String? =
            values.firstOrNull { !it.isNullOrBlank() && it != "null" }
    }
}

/** Read the body once and close it. */
fun Response.bodyText(): String = use { it.body?.string().orEmpty() }

/** String value, or null when missing or JSON null. */
fun JSONObject.stringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return optString(key).takeIf { it.isNotBlank() && it != "null" }
}
