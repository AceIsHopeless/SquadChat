package com.squadchat.app.data

import com.squadchat.app.core.model.ConnectionState
import com.squadchat.app.core.model.ConnectionStatus
import com.squadchat.app.core.model.MAX_MESSAGE_LENGTH
import com.squadchat.app.core.model.Message
import com.squadchat.app.core.repository.AuthRepository
import com.squadchat.app.core.repository.ChatRepository
import com.squadchat.app.core.repository.HistoryPage
import com.squadchat.app.core.repository.MessageStore
import com.squadchat.app.core.repository.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.UUID

/**
 * Local-only chat for development, before Supabase is connected.
 *
 * - Messages are stored on this device as JSON and shared by the app + overlay.
 * - It never fakes other people's live messages: only the signed-in user adds messages.
 * - The "connection" is a local placeholder that moves to ONLINE after a short delay.
 * - Replace with a Supabase implementation of [ChatRepository] later.
 */
class MockChatRepository(
    private val store: MessageStore,
    private val authRepository: AuthRepository,
    private val scope: CoroutineScope,
) : ChatRepository {

    private val lock = Any()

    private val _messages = MutableStateFlow<List<Message>>(emptyList())
    override val messages: StateFlow<List<Message>> = _messages.asStateFlow()

    private val _connection =
        MutableStateFlow(ConnectionStatus(ConnectionState.OFFLINE, isMock = true))
    override val connection: StateFlow<ConnectionStatus> = _connection.asStateFlow()

    private var started = false
    private var connectJob: Job? = null

    init {
        val stored = store.load().sortedBy { it.createdAt }
        if (stored.isEmpty()) {
            val seeded = seedMessages()
            _messages.value = seeded
            store.save(seeded)
        } else {
            _messages.value = stored
        }
    }

    override fun startRealtime() {
        synchronized(lock) {
            if (started) return
            started = true
            _connection.value = ConnectionStatus(ConnectionState.CONNECTING, isMock = true)
            connectJob = scope.launch {
                delay(450)
                synchronized(lock) {
                    if (started) {
                        _connection.value = ConnectionStatus(ConnectionState.ONLINE, isMock = true)
                    }
                }
            }
        }
    }

    override fun stopRealtime() {
        synchronized(lock) {
            started = false
            connectJob?.cancel()
            connectJob = null
        }
        _connection.value = ConnectionStatus(ConnectionState.OFFLINE, isMock = true)
    }

    override fun retryConnection() {
        stopRealtime()
        startRealtime()
    }

    override suspend fun sendMessage(content: String): Result<Message> {
        val text = content.trim()
        if (text.isEmpty()) {
            return Result.failure(IllegalArgumentException("Message is empty."))
        }
        if (text.length > MAX_MESSAGE_LENGTH) {
            return Result.failure(
                IllegalArgumentException("Message must be $MAX_MESSAGE_LENGTH characters or fewer.")
            )
        }
        if (_connection.value.state != ConnectionState.ONLINE) {
            return Result.failure(IOException("You are offline. The message was not sent."))
        }
        val user = (authRepository.session.value as? SessionState.SignedIn)?.user
            ?: return Result.failure(IllegalStateException("You are signed out."))

        // Small delay to mimic a network call. Nothing leaves the device.
        delay(180)

        val message = Message(
            id = UUID.randomUUID().toString(),
            senderId = user.id,
            senderUsername = user.username,
            content = text,
            createdAt = System.currentTimeMillis(),
        )
        synchronized(lock) {
            val updated = (_messages.value + message).takeLast(MAX_IN_MEMORY)
            _messages.value = updated
            store.save(updated)
        }
        return Result.success(message)
    }

    override suspend fun loadHistory(before: Long?, limit: Int): HistoryPage {
        delay(120)
        val all = _messages.value.sortedBy { it.createdAt }
        val filtered = if (before == null) all else all.filter { it.createdAt < before }
        val page = filtered.takeLast(limit.coerceAtLeast(1))
        return HistoryPage(messages = page, hasMore = filtered.size > page.size)
    }

    /** Demo content so the UI can be tested before the backend is connected. */
    private fun seedMessages(): List<Message> {
        val now = System.currentTimeMillis()
        val minute = 60_000L
        return listOf(
            Message(
                id = "demo-1",
                senderId = "local-ace",
                senderUsername = "ace",
                content = "Squad up tonight? Ranked push at 9.",
                createdAt = now - 26 * minute,
            ),
            Message(
                id = "demo-2",
                senderId = "local-looter",
                senderUsername = "looter",
                content = "I'm in. Drop at Clock Tower first.",
                createdAt = now - 18 * minute,
            ),
            Message(
                id = "demo-3",
                senderId = "local-dark",
                senderUsername = "dark",
                content = "Save me a slot. I'll bring the loot.",
                createdAt = now - 9 * minute,
            ),
            Message(
                id = "demo-4",
                senderId = "local-sankzi",
                senderUsername = "sankzi",
                content = "These demo messages are stored on this phone only.",
                createdAt = now - 3 * minute,
            ),
        )
    }

    private companion object {
        const val MAX_IN_MEMORY = 500
    }
}
