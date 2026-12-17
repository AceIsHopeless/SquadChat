package com.squadchat.app.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.squadchat.app.core.model.ConnectionState
import com.squadchat.app.core.model.Message
import com.squadchat.app.ui.components.ChatInputBar
import com.squadchat.app.ui.components.ConnectionIndicator
import com.squadchat.app.ui.components.EmptyState
import com.squadchat.app.ui.components.ErrorBanner
import com.squadchat.app.ui.components.LoadingState
import com.squadchat.app.ui.components.MessageBubble
import com.squadchat.app.ui.components.SquadBackground
import com.squadchat.app.ui.components.SquadLogo
import com.squadchat.app.ui.theme.LavenderMuted
import com.squadchat.app.ui.theme.TextPrimary

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    modifier: Modifier = Modifier,
) {
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val input by viewModel.input.collectAsStateWithLifecycle()
    val sendError by viewModel.sendError.collectAsStateWithLifecycle()

    val listState = rememberLazyListState()
    val myId = currentUser?.id

    val isLoading = connection.state == ConnectionState.CONNECTING && messages.isEmpty()
    val isOffline = connection.state == ConnectionState.OFFLINE || connection.state == ConnectionState.ERROR

    // Auto-scroll to the newest message whenever one arrives.
    LaunchedEffect(messages.size, messages.lastOrNull()?.id) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    SquadBackground(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SquadLogo(size = 42.dp)
                Spacer(Modifier.padding(start = 12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SquadChat",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.padding(top = 2.dp))
                    ConnectionIndicator(status = connection)
                }
            }

            // Message area
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (messages.isNotEmpty() && connection.state != ConnectionState.ONLINE &&
                    connection.state != ConnectionState.CONNECTING
                ) {
                    ErrorBanner(
                        message = when (connection.state) {
                            ConnectionState.RECONNECTING -> "Reconnecting to squad chat…"
                            ConnectionState.ERROR ->
                                connection.detail ?: "Connection error. Messages may be out of date."
                            else -> "You are offline. Messages may be out of date."
                        },
                        onRetry = if (connection.state == ConnectionState.RECONNECTING) null else viewModel::retryConnection,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }

                when {
                    isLoading -> {
                        LoadingState(
                            label = "Connecting to squad chat…",
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    messages.isEmpty() && isOffline -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            EmptyState(
                                title = "Connection problem",
                                subtitle = "SquadChat can't reach the chat right now.",
                            )
                            ErrorBanner(
                                message = connection.detail ?: "The chat connection is offline.",
                                onRetry = viewModel::retryConnection,
                            )
                        }
                    }

                    messages.isEmpty() -> {
                        EmptyState(
                            title = "No messages yet",
                            subtitle = "Say hi to the squad. New messages will show up here.",
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    else -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(items = messages, key = { it.id }) { message ->
                                MessageBubble(
                                    message = message,
                                    isOwn = myId != null && message.senderId == myId,
                                )
                            }
                        }
                    }
                }
            }

            if (sendError != null) {
                ErrorBanner(
                    message = sendError ?: "",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            ChatInputBar(
                value = input,
                onValueChange = viewModel::onInputChange,
                onSend = viewModel::send,
                enabled = !isLoading,
                hint = if (isOffline) "You are offline" else "Message the squad…",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}
