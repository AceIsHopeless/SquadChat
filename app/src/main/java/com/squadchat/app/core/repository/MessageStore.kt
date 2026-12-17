package com.squadchat.app.core.repository

import com.squadchat.app.core.model.Message

/**
 * Local persistent storage for chat history.
 * Swap or extend with a database later; the UI only sees ChatRepository.
 */
interface MessageStore {
    fun load(): List<Message>
    fun save(messages: List<Message>)
}
