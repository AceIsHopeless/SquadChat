package com.squadchat.app.data.supabase

import android.content.Context
import android.content.SharedPreferences
import com.squadchat.app.core.model.SQUAD_PIN_LENGTH
import com.squadchat.app.core.model.SQUAD_USERNAMES
import com.squadchat.app.core.model.User
import com.squadchat.app.core.repository.AuthFailureReason
import com.squadchat.app.core.repository.AuthRepository
import com.squadchat.app.core.repository.AuthResult
import com.squadchat.app.core.repository.SessionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException

/**
 * Supabase authentication.
 *
 * Two separate things are stored in private SharedPreferences:
 *
 * 1. The device's anonymous Supabase session (tokens + anonymous user id).
 *    It is created once and kept across app restarts AND across app logout.
 *    The server links a squad username to this anonymous user id, so keeping
 *    it lets the same member sign in again with their username and PIN.
 * 2. The signed-in member (profile id + username). Logout clears only this.
 *
 * Login flow:
 *   1. Reuse the device's anonymous session (create one only if missing/revoked).
 *   2. Call the server-side `join_squad(p_username, p_pin)` RPC with that session.
 *      For the same anonymous user the server returns the existing profile,
 *      so no duplicate profile is created and username ownership stays intact.
 *   3. On success remember the member profile; on failure show the server reason.
 *
 * Logout does NOT call /auth/v1/logout and does not delete the anonymous
 * session. A new anonymous user would get a new id and be rejected as
 * "already claimed" by join_squad.
 */
class SupabaseAuthRepository(context: Context, private val http: SupabaseHttp) : AuthRepository {

    private data class Tokens(val access: String, val refresh: String, val expiresAtMillis: Long)

    private class JoinFailure(
        val reason: AuthFailureReason,
        message: String,
        val authRejected: Boolean = false,
    ) : Exception(message)

    private class JoinSuccess(val profileId: String?, val username: String?)

    private data class AnonSession(val tokens: Tokens, val userId: String?)

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val tokenMutex = Mutex()

    /** Anonymous Supabase session of this device. Kept after logout. */
    @Volatile
    private var tokens: Tokens? = null

    @Volatile
    private var deviceUserId: String? = null

    private val _session = MutableStateFlow<SessionState>(SessionState.SignedOut)
    override val session: StateFlow<SessionState> = _session.asStateFlow()

    init {
        restoreSession()
    }

    // ------------------------------------------------------------------ session storage

    private fun restoreSession() {
        migrateLegacyPrefs()

        val access = prefs.getString(KEY_DEVICE_ACCESS, null)
        val refresh = prefs.getString(KEY_DEVICE_REFRESH, null)
        deviceUserId = prefs.getString(KEY_DEVICE_USER_ID, null)
        tokens = if (!access.isNullOrBlank() && !refresh.isNullOrBlank()) {
            Tokens(access, refresh, prefs.getLong(KEY_DEVICE_EXPIRES_AT, 0L))
        } else {
            null
        }

        val memberId = prefs.getString(KEY_MEMBER_ID, null)
        val username = prefs.getString(KEY_MEMBER_USERNAME, null)
        _session.value = if (tokens != null && !memberId.isNullOrBlank() && !username.isNullOrBlank()) {
            SessionState.SignedIn(User(memberId, username))
        } else {
            SessionState.SignedOut
        }
    }

    /**
     * Upgrade from the first Supabase build. That build stored a single token
     * pair and deleted it on logout. Move the values to the new keys so an
     * already signed-in member keeps their anonymous identity after updating.
     */
    private fun migrateLegacyPrefs() {
        if (prefs.contains(KEY_DEVICE_REFRESH)) return
        val access = prefs.getString(LEGACY_ACCESS, null)
        val refresh = prefs.getString(LEGACY_REFRESH, null)
        val memberId = prefs.getString(LEGACY_USER_ID, null)
        val username = prefs.getString(LEGACY_USERNAME, null)

        val editor = prefs.edit()
        if (!access.isNullOrBlank() && !refresh.isNullOrBlank()) {
            editor.putString(KEY_DEVICE_ACCESS, access)
                .putString(KEY_DEVICE_REFRESH, refresh)
                .putLong(KEY_DEVICE_EXPIRES_AT, prefs.getLong(LEGACY_EXPIRES_AT, 0L))
                .putString(KEY_DEVICE_USER_ID, memberId)
        }
        if (!memberId.isNullOrBlank() && !username.isNullOrBlank()) {
            editor.putString(KEY_MEMBER_ID, memberId)
                .putString(KEY_MEMBER_USERNAME, username)
        }
        editor.remove(LEGACY_ACCESS)
            .remove(LEGACY_REFRESH)
            .remove(LEGACY_EXPIRES_AT)
            .remove(LEGACY_USER_ID)
            .remove(LEGACY_USERNAME)
            .apply()
    }

    private fun persistDevice(tokens: Tokens, userId: String?) {
        val editor = prefs.edit()
            .putString(KEY_DEVICE_ACCESS, tokens.access)
            .putString(KEY_DEVICE_REFRESH, tokens.refresh)
            .putLong(KEY_DEVICE_EXPIRES_AT, tokens.expiresAtMillis)
        if (!userId.isNullOrBlank()) editor.putString(KEY_DEVICE_USER_ID, userId)
        editor.apply()
    }

    private fun persistMember(user: User) {
        prefs.edit()
            .putString(KEY_MEMBER_ID, user.id)
            .putString(KEY_MEMBER_USERNAME, user.username)
            .apply()
    }

    /** Clear the signed-in member only. The anonymous Supabase identity stays. */
    private fun clearMember() {
        prefs.edit().remove(KEY_MEMBER_ID).remove(KEY_MEMBER_USERNAME).apply()
    }

    /** Forget everything, including the anonymous identity (used when it is revoked). */
    private fun clearAllLocal() {
        tokens = null
        deviceUserId = null
        prefs.edit().clear().apply()
        _session.value = SessionState.SignedOut
    }

    // ------------------------------------------------------------------ login

    override suspend fun signIn(username: String, pin: String): AuthResult {
        val name = username.trim().lowercase()
        if (name !in SQUAD_USERNAMES) {
            return AuthResult.Failure(
                AuthFailureReason.INVALID_USERNAME,
                "Unknown username. Use ace, looter, dark or sankzi."
            )
        }
        if (pin.length != SQUAD_PIN_LENGTH || !pin.all { it.isDigit() }) {
            return AuthResult.Failure(
                AuthFailureReason.INVALID_PIN,
                "Enter the 4-digit squad PIN."
            )
        }

        return try {
            val joined = joinSquadWithRetry(name, pin)
            val user = User(
                id = joined.profileId ?: currentDeviceUserId()
                ?: return AuthResult.Failure(
                    AuthFailureReason.SERVER,
                    "The squad server did not return your profile. Try again."
                ),
                username = joined.username ?: name,
            )
            persistMember(user)
            _session.value = SessionState.SignedIn(user)
            AuthResult.Success(user)
        } catch (ce: CancellationException) {
            throw ce
        } catch (failure: JoinFailure) {
            AuthResult.Failure(failure.reason, failure.message ?: "Could not sign in. Try again.")
        } catch (e: SupabaseException) {
            val message = if (e.errorCode == "anonymous_provider_disabled" ||
                e.message.contains("anonymous", ignoreCase = true)
            ) {
                "Anonymous sign-in is turned off on the squad server. Ask the owner to enable Anonymous sign-ins in Supabase."
            } else {
                "Could not sign in right now. Try again."
            }
            AuthResult.Failure(AuthFailureReason.SERVER, message)
        } catch (e: IOException) {
            AuthResult.Failure(
                AuthFailureReason.NETWORK,
                "Can't reach the squad server. Check your connection and try again."
            )
        } catch (e: Exception) {
            AuthResult.Failure(
                AuthFailureReason.SERVER,
                "Could not sign in right now. Try again."
            )
        }
    }

    private fun currentDeviceUserId(): String? = deviceUserId

    /**
     * Call join_squad with the device's anonymous session.
     *
     * - The stored anonymous identity is reused, also after logout, so the
     *   server sees the same user id and returns the existing profile.
     * - If the server rejects the token (expired or revoked), the same identity
     *   is refreshed once. If that is not possible, a fresh anonymous session
     *   is created and the call is tried once more, so the user gets a normal
     *   "already claimed" or success answer instead of a stuck screen.
     */
    private suspend fun joinSquadWithRetry(username: String, pin: String): JoinSuccess {
        val accessToken = deviceAccessToken(forceRefresh = false)
        try {
            return callJoinSquad(accessToken, username, pin)
        } catch (failure: JoinFailure) {
            if (!failure.authRejected) throw failure

            val refreshed = try {
                freshAccessToken(forceRefresh = true)
            } catch (_: SupabaseException) {
                null
            }
            if (refreshed != null) {
                try {
                    return callJoinSquad(refreshed, username, pin)
                } catch (second: JoinFailure) {
                    if (!second.authRejected) throw second
                }
            }

            // The stored anonymous identity is no longer valid on the server.
            val fresh = createAnonymousSession()
            saveDeviceSession(fresh)
            return callJoinSquad(fresh.tokens.access, username, pin)
        }
    }

    /** Step 1: usable token for this device's anonymous user. Creates the user if missing. */
    private suspend fun deviceAccessToken(forceRefresh: Boolean): String {
        if (tokens != null) {
            val existing = freshAccessToken(forceRefresh)
            if (existing != null) return existing
        }
        val fresh = createAnonymousSession()
        saveDeviceSession(fresh)
        return fresh.tokens.access
    }

    private fun saveDeviceSession(session: AnonSession) {
        tokens = session.tokens
        deviceUserId = session.userId
        persistDevice(session.tokens, session.userId)
    }

    /** Step 2: call the server-side login function `join_squad(p_username, p_pin)`. */
    private suspend fun callJoinSquad(accessToken: String, username: String, pin: String): JoinSuccess {
        val body = JSONObject().put("p_username", username).put("p_pin", pin)
        val response = http.request(
            method = "POST",
            url = "${http.restUrl}/rpc/join_squad",
            accessToken = accessToken,
            body = body,
        )
        val text = response.bodyText()
        if (!response.isSuccessful) {
            val error = http.errorFrom(response, text)
            throw classifyJoinError(error)
        }
        return parseJoinSuccess(text, username)
    }

    private suspend fun createAnonymousSession(): AnonSession {
        val response = http.request(
            method = "POST",
            url = "${http.authUrl}/signup",
            accessToken = null,
            body = JSONObject(),
        )
        val text = response.bodyText()
        if (!response.isSuccessful) throw http.errorFrom(response, text)
        val obj = JSONObject(text)
        val access = obj.stringOrNull("access_token")
        val refresh = obj.stringOrNull("refresh_token")
        if (access == null || refresh == null) {
            throw SupabaseException(500, null, "The server did not return a session.")
        }
        val expiresAt = expiryFrom(obj)
        val userId = obj.optJSONObject("user")?.stringOrNull("id")
        return AnonSession(Tokens(access, refresh, expiresAt), userId)
    }

    private fun classifyJoinError(error: SupabaseException): JoinFailure {
        val raw = error.message.trim()
        val lower = raw.lowercase()
        val friendly = raw.takeIf { looksLikeMessage(it) }

        if (lower.contains("authentication required") || error.httpCode == 401 || error.httpCode == 403) {
            return JoinFailure(
                AuthFailureReason.SERVER,
                "The sign-in session was rejected by the squad server. Try again.",
                authRejected = true,
            )
        }
        return when {
            listOf("already", "claim", "taken", "in use", "registered", "exists")
                .any { lower.contains(it) } ->
                JoinFailure(
                    AuthFailureReason.ALREADY_CLAIMED,
                    friendly ?: "That username is already claimed on another device."
                )

            lower.contains("pin") || lower.contains("password") ->
                JoinFailure(
                    AuthFailureReason.INVALID_PIN,
                    friendly ?: "Incorrect PIN. Try again."
                )

            lower.contains("username") || lower.contains("not allowed") ||
                lower.contains("not authorized") || lower.contains("unauthorized") ||
                lower.contains("not found") || lower.contains("unknown") ||
                lower.contains("invalid") || lower.contains("allowed") ->
                JoinFailure(
                    AuthFailureReason.INVALID_USERNAME,
                    friendly ?: "Unknown username. Use ace, looter, dark or sankzi."
                )

            else -> JoinFailure(
                AuthFailureReason.SERVER,
                friendly ?: "Could not sign in right now. Try again."
            )
        }
    }

    private fun looksLikeMessage(text: String): Boolean =
        text.length in 3..160 &&
            text.first().isLetter() &&
            !text.contains("PGRST") &&
            !text.contains("violates", ignoreCase = true) &&
            !text.contains("relation", ignoreCase = true)

    /**
     * Read the `join_squad` result. The function may return:
     * - a profile row (id, username, created_at) - also when the same anonymous
     *   user signs in again
     * - a jsonb object such as {"success": true, "user_id": "...", "username": "..."}
     * - a jsonb object with an error message
     * - a JSON array or JSON string holding one of the above
     */
    private fun parseJoinSuccess(text: String, fallbackUsername: String): JoinSuccess {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed == "null") return JoinSuccess(null, fallbackUsername)

        val root: Any? = try {
            JSONTokener(trimmed).nextValue()
        } catch (_: Exception) {
            return JoinSuccess(null, fallbackUsername)
        }

        val objects = ArrayList<JSONObject>()
        fun collect(value: Any?) {
            when (value) {
                is JSONObject -> {
                    objects.add(value)
                    for (key in listOf("profile", "user", "data", "result", "record")) {
                        value.optJSONObject(key)?.let { objects.add(it) }
                    }
                }
                is JSONArray -> for (i in 0 until value.length()) collect(value.opt(i))
                is String -> {
                    val inner = value.trim()
                    if (inner.startsWith("{") || inner.startsWith("[")) {
                        try {
                            collect(JSONTokener(inner).nextValue())
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }
        collect(root)

        var profileId: String? = null
        var username: String? = null

        for (obj in objects) {
            val ok = when {
                obj.has("success") -> obj.optBoolean("success", true)
                obj.has("ok") -> obj.optBoolean("ok", true)
                else -> true
            }
            val errorText = obj.stringOrNull("error")
            if (!ok || errorText != null) {
                val message = errorText ?: obj.stringOrNull("message") ?: "Could not sign in. Try again."
                throw classifyJoinError(SupabaseException(400, obj.stringOrNull("code"), message))
            }
            if (profileId == null) {
                for (key in listOf("id", "user_id", "profile_id", "sender_id")) {
                    val value = obj.stringOrNull(key)
                    if (value != null) {
                        profileId = value
                        break
                    }
                }
            }
            if (username == null) {
                username = obj.stringOrNull("username") ?: obj.stringOrNull("p_username")
            }
        }
        return JoinSuccess(profileId, username ?: fallbackUsername)
    }

    // ------------------------------------------------------------------ token handling

    /**
     * Return a usable token for the device's anonymous session, refreshing it
     * when it is close to expiry. Returns null when the server no longer
     * accepts this identity's refresh token (local state is cleared then).
     * Throws [IOException] when the network is down.
     */
    suspend fun freshAccessToken(forceRefresh: Boolean = false): String? = tokenMutex.withLock {
        val current = tokens ?: return@withLock null
        val validFor = current.expiresAtMillis - System.currentTimeMillis()
        if (!forceRefresh && validFor > REFRESH_MARGIN_MS) return@withLock current.access

        val response = http.request(
            method = "POST",
            url = "${http.authUrl}/token?grant_type=refresh_token",
            accessToken = null,
            body = JSONObject().put("refresh_token", current.refresh),
        )
        val text = response.bodyText()
        if (!response.isSuccessful) {
            if (response.code == 400 || response.code == 401) {
                // Revoked or expired refresh token: this identity can't be used anymore.
                clearAllLocal()
                return@withLock null
            }
            throw http.errorFrom(response, text)
        }
        val obj = JSONObject(text)
        val access = obj.stringOrNull("access_token") ?: return@withLock null
        val refresh = obj.stringOrNull("refresh_token") ?: current.refresh
        val next = Tokens(access, refresh, expiryFrom(obj))
        tokens = next
        obj.optJSONObject("user")?.stringOrNull("id")?.let { deviceUserId = it }
        persistDevice(next, deviceUserId)
        next.access
    }

    private fun expiryFrom(obj: JSONObject): Long {
        val expiresAtSeconds = obj.optLong("expires_at", 0L)
        if (expiresAtSeconds > 0L) return expiresAtSeconds * 1000L
        val expiresIn = obj.optLong("expires_in", 3600L)
        return System.currentTimeMillis() + expiresIn * 1000L
    }

    // ------------------------------------------------------------------ logout

    /**
     * Sign out of the app on this device.
     *
     * The anonymous Supabase session is intentionally kept. The server ties the
     * username to this anonymous user id, so destroying the session would make
     * "Username already claimed" certain on the next login. Only the member
     * state is cleared; chat realtime and the overlay stop because the session
     * flow becomes SignedOut.
     */
    override suspend fun signOut() {
        clearMember()
        _session.value = SessionState.SignedOut
    }

    private companion object {
        const val PREFS = "squadchat_supabase_session"

        // Anonymous Supabase identity of this device (kept across logout).
        const val KEY_DEVICE_ACCESS = "device_access_token"
        const val KEY_DEVICE_REFRESH = "device_refresh_token"
        const val KEY_DEVICE_EXPIRES_AT = "device_expires_at"
        const val KEY_DEVICE_USER_ID = "device_user_id"

        // Signed-in member of the app (cleared on logout).
        const val KEY_MEMBER_ID = "member_id"
        const val KEY_MEMBER_USERNAME = "member_username"

        // Keys used by the first Supabase build.
        const val LEGACY_ACCESS = "access_token"
        const val LEGACY_REFRESH = "refresh_token"
        const val LEGACY_EXPIRES_AT = "expires_at"
        const val LEGACY_USER_ID = "user_id"
        const val LEGACY_USERNAME = "username"

        const val REFRESH_MARGIN_MS = 60_000L
    }
}
