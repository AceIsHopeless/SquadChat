package com.squadchat.app.data.supabase

import com.squadchat.app.core.model.ConnectionState
import com.squadchat.app.core.model.ConnectionStatus
import com.squadchat.app.core.model.MAX_MESSAGE_LENGTH
import com.squadchat.app.core.model.Message
import com.squadchat.app.core.repository.ChatRepository
import com.squadchat.app.core.repository.HistoryPage
import com.squadchat.app.core.repository.SessionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/**
 * Supabase chat repository.
 *
 * - Messages come from the `messages` table (id, sender_id, content, created_at).
 * - Sender names come from the `profiles` table and are cached in memory.
 * - History pages use REST (PostgREST); new messages arrive through a
 *   Supabase Realtime WebSocket (postgres_changes INSERT on public.messages).
 * - No polling: the app only sends a WebSocket heartbeat and reconnects with
 *   backoff when the socket drops. After a reconnect it catches up on missed
 *   rows with one REST query.
 * - Duplicate messages are dropped by id in one place ([addMessage]).
 */
class SupabaseChatRepository(
    private val http: SupabaseHttp,
    private val auth: SupabaseAuthRepository,
    private val scope: CoroutineScope,
) : ChatRepository {

    private val lock = Any()
    private val timeline = ArrayList<Message>() // ascending by time
    private val seenIds = HashSet<String>()

    private val _messages = MutableStateFlow<List<Message>>(emptyList())
    override val messages: StateFlow<List<Message>> = _messages.asStateFlow()

    private val _connection = MutableStateFlow(ConnectionStatus(ConnectionState.OFFLINE))
    override val connection: StateFlow<ConnectionStatus> = _connection.asStateFlow()

    /** profile id -> username. At most four entries. */
    private val profiles = ConcurrentHashMap<String, String>()

    @Volatile
    private var started = false

    @Volatile
    private var hasLoadedOnce = false

    @Volatile
    private var lastCreatedAt: Long? = null

    private var loopJob: Job? = null

    // ------------------------------------------------------------------ lifecycle

    override fun startRealtime() {
        synchronized(lock) {
            if (started) return
            started = true
            loopJob = scope.launch { runRealtimeLoop() }
        }
    }

    override fun stopRealtime() {
        val job: Job?
        synchronized(lock) {
            started = false
            job = loopJob
            loopJob = null
        }
        job?.cancel()
        synchronized(lock) {
            timeline.clear()
            seenIds.clear()
            lastCreatedAt = null
            hasLoadedOnce = false
            profiles.clear()
            _messages.value = emptyList()
        }
        _connection.value = ConnectionStatus(ConnectionState.OFFLINE)
    }

    override fun retryConnection() {
        synchronized(lock) {
            if (!started) return
            loopJob?.cancel()
            _connection.value = ConnectionStatus(
                if (hasLoadedOnce) ConnectionState.RECONNECTING else ConnectionState.CONNECTING
            )
            loopJob = scope.launch { runRealtimeLoop() }
        }
    }

    // ------------------------------------------------------------------ realtime loop

    private suspend fun runRealtimeLoop() {
        var attempt = 0
        var lastFailure: String? = null
        while (started && currentCoroutineContext().isActive) {
            try {
                if (auth.session.value !is SessionState.SignedIn) break

                if (!hasLoadedOnce) {
                    if (attempt == 0) {
                        _connection.value = ConnectionStatus(ConnectionState.CONNECTING)
                    }
                    loadLatestPage()
                    hasLoadedOnce = true
                } else {
                    catchUp()
                }

                joinAndListen { attempt = 0 }

                // The channel closed after being joined; reconnect.
                if (started) throw IOException("Realtime connection closed.")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (!started) break
                if (auth.session.value !is SessionState.SignedIn) break
                lastFailure = friendlyError(e)
                val waitMs = min(MAX_BACKOFF_MS, BASE_BACKOFF_MS shl min(attempt, 4))
                attempt++
                _connection.value = ConnectionStatus(
                    ConnectionState.RECONNECTING,
                    detail = lastFailure,
                )
                delay(waitMs)
            }
        }
        if (!started) return
        _connection.value = ConnectionStatus(
            ConnectionState.OFFLINE,
            detail = lastFailure,
        )
    }

    private fun friendlyError(e: Exception): String = when (e) {
        is SupabaseException -> when (e.httpCode) {
            401, 403 -> "Your session ended. Open SquadChat and sign in again."
            else -> e.message
        }
        is IOException -> if (e.message?.startsWith("Realtime") == true) {
            "Realtime connection lost. Reconnecting…"
        } else {
            "Can't reach the squad server. Check your connection."
        }
        else -> e.message ?: "Connection problem."
    }

    private suspend fun loadLatestPage() {
        val rows = fetchMessages("$MSG_COLUMNS&order=created_at.desc&limit=$LATEST_LIMIT")
        for (message in rows.reversed()) addMessage(message, notify = false)
        synchronized(lock) { _messages.value = timeline.toList() }
    }

    /** Fetch rows newer than the newest message we have (after a reconnect). */
    private suspend fun catchUp() {
        val since = lastCreatedAt ?: return
        val iso = Instant.ofEpochMilli(since).toString()
        val rows = fetchMessages(
            "$MSG_COLUMNS&created_at=gte.${SupabaseHttp.urlEncode(iso)}&order=created_at.desc&limit=$CATCH_UP_LIMIT"
        )
        var added = false
        for (message in rows.reversed()) {
            if (addMessage(message, notify = false)) added = true
        }
        if (added) synchronized(lock) { _messages.value = timeline.toList() }
    }

    private sealed interface SocketEvent {
        data object Opened : SocketEvent
        data class Text(val text: String) : SocketEvent
        data class Closed(val reason: String) : SocketEvent
    }

    /**
     * Open the Realtime WebSocket, join the postgres_changes channel and read
     * events until the socket closes. Suspends for the life of the channel.
     */
    private suspend fun joinAndListen(onJoined: () -> Unit) {
        val firstToken = auth.freshAccessToken(false)
            ?: throw IOException("Realtime: you are signed out.")
        val events = Channel<SocketEvent>(Channel.UNLIMITED)
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                events.trySend(SocketEvent.Opened)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                events.trySend(SocketEvent.Text(text))
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                events.trySend(SocketEvent.Closed("Realtime connection closed ($code)."))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                events.trySend(SocketEvent.Closed("Realtime connection failed."))
            }
        }

        val ws = http.client.newWebSocket(Request.Builder().url(http.realtimeUrl).build(), listener)
        val topic = "realtime:messages"
        var refCounter = 0
        val joinRef = "join-${++refCounter}"
        var currentToken = firstToken
        var joined = false
        var heartbeatJob: Job? = null

        try {
            coroutineScope {
                heartbeatJob = launch {
                    var hbCounter = 0
                    var tokenCounter = 0
                    while (isActive) {
                        delay(HEARTBEAT_MS)
                        val heartbeat = JSONObject()
                            .put("topic", "phoenix")
                            .put("event", "heartbeat")
                            .put("payload", JSONObject())
                            .put("ref", "hb-${++hbCounter}")
                        if (!ws.send(heartbeat.toString())) {
                            ws.cancel()
                            break
                        }
                        try {
                            val fresh = auth.freshAccessToken(false) ?: run {
                                ws.cancel()
                                null
                            } ?: break
                            if (fresh != currentToken) {
                                currentToken = fresh
                                if (joined) {
                                    val update = JSONObject()
                                        .put("topic", topic)
                                        .put("event", "access_token")
                                        .put("payload", JSONObject().put("access_token", fresh))
                                        .put("ref", "token-${++tokenCounter}")
                                    ws.send(update.toString())
                                }
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            // Keep the socket; the REST layer reports errors.
                        }
                    }
                }

                while (true) {
                    when (val event = events.receive()) {
                        SocketEvent.Opened -> {
                            val join = JSONObject()
                                .put("topic", topic)
                                .put("event", "phx_join")
                                .put("ref", joinRef)
                                .put(
                                    "payload",
                                    JSONObject()
                                        .put(
                                            "config",
                                            JSONObject().put(
                                                "postgres_changes",
                                                JSONArray().put(
                                                    JSONObject()
                                                        .put("event", "INSERT")
                                                        .put("schema", "public")
                                                        .put("table", "messages")
                                                )
                                            )
                                        )
                                        .put("access_token", currentToken)
                                )
                            ws.send(join.toString())
                        }

                        is SocketEvent.Text -> {
                            val obj = try {
                                JSONObject(event.text)
                            } catch (_: Exception) {
                                continue
                            }
                            val eventName = obj.optString("event")
                            val ref = obj.optString("ref")
                            when (eventName) {
                                "phx_reply" -> {
                                    if (ref != joinRef) continue
                                    val payload = obj.optJSONObject("payload")
                                    if (payload?.optString("status") == "ok") {
                                        joined = true
                                        onJoined()
                                        _connection.value = ConnectionStatus(ConnectionState.ONLINE)
                                    } else {
                                        // Usually an expired token: refresh before the next try.
                                        try {
                                            auth.freshAccessToken(forceRefresh = true)
                                        } catch (_: Exception) {
                                        }
                                        throw IOException("Realtime join was rejected.")
                                    }
                                }

                                "postgres_changes" -> handleRealtimeChange(obj)

                                "phx_error", "phx_close" -> {
                                    if (obj.optString("topic") == topic || obj.optString("topic").isEmpty()) {
                                        throw IOException("Realtime channel closed.")
                                    }
                                }
                            }
                        }

                        is SocketEvent.Closed -> throw IOException(event.reason)
                    }
                }
            }
        } finally {
            heartbeatJob?.cancel()
            ws.cancel()
            events.close()
        }
    }

    private suspend fun handleRealtimeChange(obj: JSONObject) {
        val payload = obj.optJSONObject("payload") ?: return
        val data = payload.optJSONObject("data")
        val record = data?.optJSONObject("new")
            ?: data?.optJSONObject("record")
            ?: payload.optJSONObject("record")
            ?: payload.optJSONObject("new")
            ?: return
        val eventType = data?.stringOrNull("eventType")
            ?: data?.stringOrNull("type")
            ?: payload.stringOrNull("type")
            ?: payload.stringOrNull("eventType")
        if (eventType != null && eventType != "INSERT") return
        val table = data?.stringOrNull("table") ?: payload.stringOrNull("table")
        if (table != null && table != "messages") return
        addMessage(rowToMessage(record))
    }

    // ------------------------------------------------------------------ sending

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
        val user = (auth.session.value as? SessionState.SignedIn)?.user
            ?: return Result.failure(IllegalStateException("You are signed out."))

        // Known before the insert, so the Realtime echo resolves without a lookup.
        profiles[user.id] = user.username

        return try {
            val body = JSONObject()
                .put("sender_id", user.id)
                .put("content", text)
            val responseText = authedRequest(
                method = "POST",
                url = "${http.restUrl}/messages?select=id,sender_id,content,created_at",
                body = body,
                extraHeaders = mapOf("Prefer" to "return=representation"),
            )
            val array = JSONArray(responseText)
            val row = array.optJSONObject(0)
                ?: throw IOException("The server did not return the saved message.")
            val message = Message(
                id = row.stringOrNull("id") ?: throw IOException("The saved message has no id."),
                senderId = row.stringOrNull("sender_id") ?: user.id,
                senderUsername = user.username,
                content = row.stringOrNull("content") ?: text,
                createdAt = parseTimestamp(row.stringOrNull("created_at")),
            )
            addMessage(message)
            Result.success(message)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(IOException(friendlySendError(e)))
        }
    }

    private fun friendlySendError(e: Exception): String {
        val message = e.message.orEmpty()
        val lower = message.lowercase()
        return when {
            e is SupabaseException && e.httpCode == 401 -> "Your session ended. Sign in again."
            lower.contains("row-level security") || lower.contains("permission denied") ||
                lower.contains("policy") -> "The squad server refused the message."
            e is SupabaseException && e.httpCode >= 500 -> "The squad server had a problem. Try again."
            e is IOException && message.isBlank() -> "You are offline. The message was not sent."
            e is IOException && !message.startsWith("The ") -> "You are offline. The message was not sent."
            else -> message.ifBlank { "Message could not be sent. Try again." }
        }
    }

    // ------------------------------------------------------------------ history

    override suspend fun loadHistory(before: Long?, limit: Int): HistoryPage {
        val safeLimit = limit.coerceIn(1, 100)
        val query = StringBuilder("$MSG_COLUMNS&order=created_at.desc&limit=${safeLimit + 1}")
        if (before != null) {
            query.append("&created_at=lt.")
                .append(SupabaseHttp.urlEncode(Instant.ofEpochMilli(before).toString()))
        }
        val rows = try {
            fetchMessages(query.toString())
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: SupabaseException) {
            throw IOException(
                if (e.httpCode == 401) "Your session ended. Sign in again."
                else "Could not load chat history. Try again."
            )
        } catch (e: IOException) {
            throw IOException("Can't reach the squad server. Check your connection.")
        }
        val hasMore = rows.size > safeLimit
        return HistoryPage(rows.take(safeLimit).reversed(), hasMore)
    }

    // ------------------------------------------------------------------ REST helpers

    private suspend fun authedRequest(
        method: String,
        url: String,
        body: JSONObject?,
        extraHeaders: Map<String, String> = emptyMap(),
    ): String {
        var token = auth.freshAccessToken(false)
            ?: throw SupabaseException(401, null, "Your session ended. Sign in again.")
        var response = http.request(method, url, accessToken = token, body = body, extraHeaders = extraHeaders)
        var text = response.bodyText()
        if (response.code == 401) {
            token = auth.freshAccessToken(true)
                ?: throw SupabaseException(401, null, "Your session ended. Sign in again.")
            response = http.request(method, url, accessToken = token, body = body, extraHeaders = extraHeaders)
            text = response.bodyText()
        }
        if (!response.isSuccessful) throw http.errorFrom(response, text)
        return text
    }

    private suspend fun fetchMessages(query: String): List<Message> {
        val text = authedRequest("GET", "${http.restUrl}/messages?$query", null)
        val array = JSONArray(text)
        val result = ArrayList<Message>(array.length())
        for (i in 0 until array.length()) {
            val row = array.optJSONObject(i) ?: continue
            result.add(rowToMessage(row))
        }
        return result
    }

    private suspend fun rowToMessage(row: JSONObject): Message {
        val senderId = row.stringOrNull("sender_id").orEmpty()
        return Message(
            id = row.stringOrNull("id").orEmpty(),
            senderId = senderId,
            senderUsername = resolveUsername(senderId),
            content = row.stringOrNull("content").orEmpty(),
            createdAt = parseTimestamp(row.stringOrNull("created_at")),
        )
    }

    /** Sender username from the `profiles` table, cached per profile id. */
    private suspend fun resolveUsername(senderId: String): String {
        if (senderId.isBlank()) return UNKNOWN_USER
        profiles[senderId]?.let { return it }
        val me = (auth.session.value as? SessionState.SignedIn)?.user
        if (me != null && me.id == senderId) {
            profiles[senderId] = me.username
            return me.username
        }
        return try {
            val text = authedRequest(
                method = "GET",
                url = "${http.restUrl}/profiles?select=id,username&id=eq.${SupabaseHttp.urlEncode(senderId)}&limit=1",
                body = null,
            )
            val array = JSONArray(text)
            var name: String? = null
            for (i in 0 until array.length()) {
                val row = array.optJSONObject(i) ?: continue
                val id = row.stringOrNull("id")
                val username = row.stringOrNull("username")
                if (id != null && username != null) {
                    profiles[id] = username
                    if (id == senderId) name = username
                }
            }
            name ?: UNKNOWN_USER
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            UNKNOWN_USER
        }
    }

    private fun parseTimestamp(value: String?): Long {
        if (value.isNullOrBlank()) return System.currentTimeMillis()
        return try {
            OffsetDateTime.parse(value).toInstant().toEpochMilli()
        } catch (_: Exception) {
            try {
                Instant.parse(value).toEpochMilli()
            } catch (_: Exception) {
                value.toLongOrNull() ?: System.currentTimeMillis()
            }
        }
    }

    // ------------------------------------------------------------------ timeline + dedup

    /**
     * Single entry point for every message (history, Realtime, own sends).
     * Returns false and changes nothing when the id is already known.
     */
    private fun addMessage(message: Message, notify: Boolean = true): Boolean {
        if (message.id.isBlank()) return false
        val added = synchronized(lock) {
            if (!seenIds.add(message.id)) return false
            var index = timeline.size
            while (index > 0 && timeline[index - 1].createdAt > message.createdAt) index--
            timeline.add(index, message)
            while (timeline.size > MAX_IN_MEMORY) {
                val removed = timeline.removeAt(0)
                seenIds.remove(removed.id)
            }
            val newest = lastCreatedAt
            if (newest == null || message.createdAt > newest) lastCreatedAt = message.createdAt
            if (notify) _messages.value = timeline.toList()
            true
        }
        return added
    }

    private companion object {
        const val MSG_COLUMNS = "select=id,sender_id,content,created_at"
        const val LATEST_LIMIT = 50
        const val CATCH_UP_LIMIT = 200
        const val MAX_IN_MEMORY = 500
        const val HEARTBEAT_MS = 25_000L
        const val BASE_BACKOFF_MS = 1_000L
        const val MAX_BACKOFF_MS = 15_000L
        const val UNKNOWN_USER = "Squad member"
    }
}
