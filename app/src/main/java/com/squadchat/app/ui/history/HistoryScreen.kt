package com.squadchat.app.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.squadchat.app.core.model.Message
import com.squadchat.app.core.repository.SessionState
import com.squadchat.app.ui.components.EmptyState
import com.squadchat.app.ui.components.ErrorBanner
import com.squadchat.app.ui.components.LoadingState
import com.squadchat.app.ui.components.MessageBubble
import com.squadchat.app.ui.components.Pill
import com.squadchat.app.ui.components.SquadBackground
import com.squadchat.app.ui.theme.LavenderMuted
import com.squadchat.app.ui.theme.OutlinePurple
import com.squadchat.app.ui.theme.PrimaryPurple
import com.squadchat.app.ui.theme.TextPrimary
import com.squadchat.app.ui.util.formatDayLabel
import com.squadchat.app.ui.util.squadViewModel

private sealed interface HistoryRow {
    data class Day(val label: String) : HistoryRow
    data class Msg(val message: Message) : HistoryRow
}

@Composable
fun HistoryScreen(
    currentUserId: String?,
    modifier: Modifier = Modifier,
) {
    val viewModel: HistoryViewModel = squadViewModel { HistoryViewModel(it.chatRepository) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var didInitialScroll by remember { mutableStateOf(false) }

    val rows = remember(state.messages) {
        buildList {
            var lastLabel: String? = null
            for (message in state.messages) {
                val label = formatDayLabel(message.createdAt)
                if (label != lastLabel) {
                    add(HistoryRow.Day(label))
                    lastLabel = label
                }
                add(HistoryRow.Msg(message))
            }
        }
    }

    // Start at the newest message once the first page is ready.
    LaunchedEffect(rows.size) {
        if (!didInitialScroll && rows.isNotEmpty()) {
            listState.scrollToItem(rows.lastIndex)
            didInitialScroll = true
        }
    }

    SquadBackground(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Chat history",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Every squad message, saved for later.",
                        style = MaterialTheme.typography.bodySmall,
                        color = LavenderMuted,
                    )
                }
                if (state.messages.isNotEmpty()) {
                    Pill(text = "${state.messages.size} messages")
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    state.isLoading -> {
                        LoadingState(
                            label = "Loading chat history…",
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    state.error != null && state.messages.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            ErrorBanner(message = state.error ?: "", onRetry = viewModel::retry)
                        }
                    }

                    state.messages.isEmpty() -> {
                        EmptyState(
                            title = "No history yet",
                            subtitle = "Messages you send will be saved here.",
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    else -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (state.hasMore) {
                                item(key = "load-older") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        OutlinedButton(
                                            onClick = viewModel::loadOlder,
                                            enabled = !state.isLoadingOlder,
                                            shape = RoundedCornerShape(50),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = PrimaryPurple,
                                                containerColor = Color.Transparent,
                                            ),
                                            border = androidx.compose.foundation.BorderStroke(1.dp, OutlinePurple),
                                        ) {
                                            if (state.isLoadingOlder) {
                                                CircularProgressIndicator(
                                                    color = PrimaryPurple,
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                                Spacer(Modifier.size(8.dp))
                                            }
                                            Text(
                                                text = if (state.isLoadingOlder) "Loading…" else "Load older messages",
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                }
                            }

                            items(
                                items = rows,
                                key = { row ->
                                    when (row) {
                                        is HistoryRow.Day -> "day-${row.label}"
                                        is HistoryRow.Msg -> row.message.id
                                    }
                                },
                            ) { row ->
                                when (row) {
                                    is HistoryRow.Day -> DayHeader(row.label)
                                    is HistoryRow.Msg -> MessageBubble(
                                        message = row.message,
                                        isOwn = row.message.senderId == currentUserId,
                                        showSender = true,
                                    )
                                }
                            }

                            if (state.error != null) {
                                item(key = "history-error") {
                                    ErrorBanner(
                                        message = state.error ?: "",
                                        onRetry = viewModel::retry,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayHeader(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        Pill(text = label, color = LavenderMuted)
    }
}
