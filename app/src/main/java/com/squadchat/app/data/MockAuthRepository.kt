package com.squadchat.app.data

import android.content.Context
import com.squadchat.app.core.model.SQUAD_PIN_LENGTH
import com.squadchat.app.core.model.SQUAD_USERNAMES
import com.squadchat.app.core.model.User
import com.squadchat.app.core.repository.AuthFailureReason
import com.squadchat.app.core.repository.AuthRepository
import com.squadchat.app.core.repository.AuthResult
import com.squadchat.app.core.repository.SessionState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Local-only authentication for development, before Supabase is connected.
 *
 * It applies the squad rules (four allowed usernames + shared PIN) on the
 * device. It does NOT claim a server is reachable. When the backend is ready,
 * replace this with a Supabase implementation of [AuthRepository] that signs
 * in anonymously and calls the server-side login function. PIN secrets must
 * live on the server at that point.
 */
class MockAuthRepository(context: Context) : AuthRepository {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _session = MutableStateFlow<SessionState>(restoreSession())
    override val session: StateFlow<SessionState> = _session.asStateFlow()

    private fun restoreSession(): SessionState {
        val id = prefs.getString(KEY_ID, null)
        val username = prefs.getString(KEY_USERNAME, null)
        return if (!id.isNullOrBlank() && !username.isNullOrBlank() && username in SQUAD_USERNAMES) {
            SessionState.SignedIn(User(id, username))
        } else {
            SessionState.SignedOut
        }
    }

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

        // Simulated round-trip to the future login function. No network call is made.
        delay(650)

        if (pin != LOCAL_DEMO_PIN) {
            return AuthResult.Failure(
                AuthFailureReason.INVALID_PIN,
                "Incorrect PIN. Try again."
            )
        }

        val user = User(id = "local-$name", username = name)
        prefs.edit().putString(KEY_ID, user.id).putString(KEY_USERNAME, user.username).apply()
        _session.value = SessionState.SignedIn(user)
        return AuthResult.Success(user)
    }

    override suspend fun signOut() {
        delay(150)
        prefs.edit().clear().apply()
        _session.value = SessionState.SignedOut
    }

    private companion object {
        const val PREFS = "squadchat_session"
        const val KEY_ID = "user_id"
        const val KEY_USERNAME = "username"

        /** Shared squad PIN for local testing only. Server-side check comes with Supabase. */
        const val LOCAL_DEMO_PIN = "0000"
    }
}
