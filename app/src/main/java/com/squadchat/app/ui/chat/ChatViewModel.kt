package com.squadchat.app.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.squadchat.app.core.model.ConnectionStatus
import com.squadchat.app.core.model.MAX_MESSAGE_LENGTH
import com.squadchat.app.core.model.Message
import com.squadchat.app.core.model.User
import com.squadchat.app.core.repository.AuthRepository
import com.squadchat.app.core.repository.ChatRepository
import com.squadchat.app.core.repository.SessionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatViewModel(
    private val chatRepository: ChatRepository,
    authRepository: AuthRepository,
) : ViewModel() {

    val messages: StateFlow<List<Message>> = chatRepository.messages
    val connection: StateFlow<ConnectionStatus> = chatRepository.connection

    val currentUser: StateFlow<User?> = authRepository.session
        .map { (it as? SessionState.SignedIn)?.user }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = (authRepository.session.value as? SessionState.SignedIn)?.user,
        )

    private val _input = MutableStateFlow("")
    val input: StateFlow<String> = _input.asStateFlow()

    private val _sendError = MutableStateFlow<String?>(null)
    val sendError: StateFlow<String?> = _sendError.asStateFlow()

    private var sending = false

    fun onInputChange(value: String) {
        _input.value = value.take(MAX_MESSAGE_LENGTH)
        if (_sendError.value != null) _sendError.value = null
    }

    fun send() {
        val text = _input.value.trim()
        if (text.isEmpty() || sending) return
        if (text.length > MAX_MESSAGE_LENGTH) {
            _sendError.value = "Message must be $MAX_MESSAGE_LENGTH characters or fewer."
            return
        }
        sending = true
        viewModelScope.launch {
            val result = chatRepository.sendMessage(text)
            sending = false
            result
                .onSuccess {
                    // Only clear the field if the user has not typed something new.
                    if (_input.value.trim() == text) _input.value = ""
                    _sendError.value = null
                }
                .onFailure { error ->
                    _sendError.value = error.message ?: "Message could not be sent. Try again."
                }
        }
    }

    fun dismissSendError() {
        _sendError.value = null
    }

    fun retryConnection() {
        chatRepository.retryConnection()
    }
}
