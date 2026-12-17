package com.squadchat.app.core.repository

import com.squadchat.app.core.model.User
import kotlinx.coroutines.flow.StateFlow

sealed interface AuthResult {
    data class Success(val user: User) : AuthResult
    data class Failure(val reason: AuthFailureReason, val message: String) : AuthResult
}

enum class AuthFailureReason {
    INVALID_USERNAME,
    INVALID_PIN,
    ALREADY_CLAIMED,
    NETWORK,
    SERVER,
}

sealed interface SessionState {
    data object Loading : SessionState
    data object SignedOut : SessionState
    data class SignedIn(val user: User) : SessionState
}

/**
 * Authentication boundary.
 *
 * The Supabase implementation signs in anonymously, calls the server-side
 * `join_squad` function with (username, pin), then keeps the returned session.
 * Nothing above this interface needs to change.
 */
interface AuthRepository {
    val session: StateFlow<SessionState>

    suspend fun signIn(username: String, pin: String): AuthResult

    suspend fun signOut()
}
