package com.squadchat.app.data

import android.util.Log
import com.squadchat.app.core.model.Message
import com.squadchat.app.core.repository.MessageStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Small JSON-file store for the local demo. Bounded to [MAX_STORED] messages
 * so memory and disk stay small. Replaced by the backend/DB later.
 */
class JsonFileMessageStore(private val file: File) : MessageStore {

    @Synchronized
    override fun load(): List<Message> {
        if (!file.exists()) return emptyList()
        return try {
            val array = JSONArray(file.readText())
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    add(
                        Message(
                            id = o.optString("id"),
                            senderId = o.optString("sender_id"),
                            senderUsername = o.optString("sender_username"),
                            content = o.optString("content"),
                            createdAt = o.optLong("created_at"),
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not read chat history; starting empty.", e)
            emptyList()
        }
    }

    @Synchronized
    override fun save(messages: List<Message>) {
        try {
            val trimmed = if (messages.size > MAX_STORED) messages.takeLast(MAX_STORED) else messages
            val array = JSONArray()
            for (m in trimmed) {
                array.put(
                    JSONObject()
                        .put("id", m.id)
                        .put("sender_id", m.senderId)
                        .put("sender_username", m.senderUsername)
                        .put("content", m.content)
                        .put("created_at", m.createdAt)
                )
            }
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(array.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(array.toString())
                tmp.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not save chat history.", e)
        }
    }

    private companion object {
        const val TAG = "MessageStore"
        const val MAX_STORED = 500
    }
}
