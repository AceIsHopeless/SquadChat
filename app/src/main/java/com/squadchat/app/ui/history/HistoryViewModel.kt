package com.squadchat.app.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.squadchat.app.core.model.Message
import com.squadchat.app.core.repository.ChatRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HistoryUiState(
    /** Ascending by time (oldest first). */
    val messages: List<Message> = emptyList(),
    val isLoading: Boolean = true,
    val isLoadingOlder: Boolean = false,
    val hasMore: Boolean = false,
    val error: String? = null,
)

class HistoryViewModel(private val chatRepository: ChatRepository) : ViewModel() {

    private data class LoadState(
        val isLoading: Boolean = true,
        val isLoadingOlder: Boolean = false,
        val hasMore: Boolean = false,
        val error: String? = null,
    )

    private val loadedOlder = MutableStateFlow<List<Message>>(emptyList())
    private val loadState = MutableStateFlow(LoadState())

    /** Newest timestamp of the first page; live messages newer than this are appended. */
    private var baselineNewest: Long? = null
    private var oldestShown: Long? = null

    val uiState: StateFlow<HistoryUiState> =
        combine(chatRepository.messages, loadedOlder, loadState) { live, older, load ->
            val baseline = baselineNewest
            val fresh = if (baseline == null) emptyList() else live.filter { it.createdAt > baseline }
            val merged = (older + fresh).distinctBy { it.id }.sortedBy { it.createdAt }
            HistoryUiState(
                messages = merged,
                isLoading = load.isLoading,
                isLoadingOlder = load.isLoadingOlder,
                hasMore = load.hasMore,
                error = load.error,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HistoryUiState(),
        )

    init {
        loadInitial()
    }

    private fun loadInitial() {
        viewModelScope.launch {
            loadState.update { it.copy(isLoading = true, error = null) }
            try {
                val page = chatRepository.loadHistory(before = null, limit = PAGE_SIZE)
                baselineNewest = page.messages.lastOrNull()?.createdAt
                oldestShown = page.messages.firstOrNull()?.createdAt
                loadedOlder.value = page.messages
                loadState.update {
                    it.copy(isLoading = false, hasMore = page.hasMore && page.messages.isNotEmpty())
                }
            } catch (e: Exception) {
                loadState.update {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: "Could not load chat history.",
                    )
                }
            }
        }
    }

    fun loadOlder() {
        val state = loadState.value
        if (state.isLoadingOlder || !state.hasMore) return
        val before = oldestShown ?: return
        viewModelScope.launch {
            loadState.update { it.copy(isLoadingOlder = true, error = null) }
            try {
                val page = chatRepository.loadHistory(before = before, limit = PAGE_SIZE)
                if (page.messages.isNotEmpty()) {
                    oldestShown = page.messages.first().createdAt
                }
                loadedOlder.update { current ->
                    (page.messages + current).distinctBy { it.id }.sortedBy { it.createdAt }
                }
                loadState.update {
                    it.copy(
                        isLoadingOlder = false,
                        hasMore = page.hasMore && page.messages.isNotEmpty(),
                    )
                }
            } catch (e: Exception) {
                loadState.update {
                    it.copy(
                        isLoadingOlder = false,
                        error = e.message ?: "Could not load older messages.",
                    )
                }
            }
        }
    }

    fun retry() {
        if (loadState.value.isLoading) return
        loadInitial()
    }

    private companion object {
        const val PAGE_SIZE = 40
    }
}
