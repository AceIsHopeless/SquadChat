package com.squadchat.app.core.repository

import com.squadchat.app.core.model.ConnectionStatus
import com.squadchat.app.core.model.Message
import kotlinx.coroutines.flow.StateFlow

data class HistoryPage(
    /** Ascending by time (oldest first). */
    val messages: List<Message>,
    val hasMore: Boolean,
)

/**
 * Chat boundary. The future Supabase implementation will use real-time
 * subscriptions for [messages] and [connection], and the `messages` table
 * for [sendMessage] and [loadHistory].
 */
interface ChatRepository {
    /** Live timeline, ascending by time (newest last). */
    val messages: StateFlow<List<Message>>

    val connection: StateFlow<ConnectionStatus>

    /** Open the real-time channel. Safe to call more than once. */
    fun startRealtime()

    /** Close the real-time channel and stop all network work. */
    fun stopRealtime()

    /** Try to reconnect after a drop or an error. */
    fun retryConnection()

    /** Send a message of 1..MAX_MESSAGE_LENGTH characters. */
    suspend fun sendMessage(content: String): Result<Message>

    /**
     * Load a page of history older than [before] (epoch millis of the oldest
     * message already shown). Pass null for the newest page.
     */
    suspend fun loadHistory(before: Long?, limit: Int): HistoryPage
}
