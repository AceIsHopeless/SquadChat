package com.squadchat.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.squadchat.app.R
import com.squadchat.app.core.model.ConnectionState
import com.squadchat.app.core.model.ConnectionStatus
import com.squadchat.app.core.model.MAX_MESSAGE_LENGTH
import com.squadchat.app.core.model.Message
import com.squadchat.app.ui.theme.BgDeep
import com.squadchat.app.ui.theme.BgDeepBottom
import com.squadchat.app.ui.theme.BgDeepTop
import com.squadchat.app.ui.theme.BubbleOther
import com.squadchat.app.ui.theme.BubbleOwnEnd
import com.squadchat.app.ui.theme.BubbleOwnStart
import com.squadchat.app.ui.theme.CardDark
import com.squadchat.app.ui.theme.CardElevated
import com.squadchat.app.ui.theme.ErrorContainer
import com.squadchat.app.ui.theme.ErrorRed
import com.squadchat.app.ui.theme.Lavender
import com.squadchat.app.ui.theme.LavenderMuted
import com.squadchat.app.ui.theme.OfflineGrey
import com.squadchat.app.ui.theme.OnlineGreen
import com.squadchat.app.ui.theme.OnErrorContainer
import com.squadchat.app.ui.theme.OutlinePurple
import com.squadchat.app.ui.theme.OutlineSoft
import com.squadchat.app.ui.theme.PrimaryPurple
import com.squadchat.app.ui.theme.PrimaryPurpleDeep
import com.squadchat.app.ui.theme.TextPrimary
import com.squadchat.app.ui.theme.WarnAmber
import com.squadchat.app.ui.util.formatMessageTime
import com.squadchat.app.ui.util.senderColor

/** Deep purple gradient background used by every screen. */
@Composable
fun SquadBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BgDeepTop, BgDeep, BgDeepBottom))),
        content = content,
    )
}

/** Rounded dark-purple card with a subtle border. */
@Composable
fun SquadCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = CardDark,
        border = BorderStroke(1.dp, OutlineSoft),
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

/** App mark: purple gradient tile with a chat bubble. */
@Composable
fun SquadLogo(size: Dp = 72.dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF9B6BFF), Color(0xFF4C1D95))))
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_chat),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(size * 0.5f),
        )
    }
}

@Composable
fun Pill(
    text: String,
    color: Color = Lavender,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.28f)),
    ) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}

fun connectionLabel(status: ConnectionStatus): String = when (status.state) {
    ConnectionState.ONLINE -> if (status.isMock) "Online · local demo" else "Online"
    ConnectionState.CONNECTING -> "Connecting…"
    ConnectionState.RECONNECTING -> "Reconnecting…"
    ConnectionState.OFFLINE -> if (status.isMock) "Offline · local demo" else "Offline"
    ConnectionState.ERROR -> "Connection error"
}

fun connectionColor(state: ConnectionState): Color = when (state) {
    ConnectionState.ONLINE -> OnlineGreen
    ConnectionState.CONNECTING, ConnectionState.RECONNECTING -> WarnAmber
    ConnectionState.OFFLINE -> OfflineGrey
    ConnectionState.ERROR -> ErrorRed
}

@Composable
fun ConnectionIndicator(
    status: ConnectionStatus,
    modifier: Modifier = Modifier,
) {
    val color = connectionColor(status.state)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = connectionLabel(status),
            style = MaterialTheme.typography.labelSmall,
            color = if (status.state == ConnectionState.OFFLINE) LavenderMuted else color,
            maxLines = 1,
        )
    }
}

/**
 * Chat bubble. Own messages sit on the right in a purple gradient;
 * other members sit on the left in a dark card with their accent name.
 */
@Composable
fun MessageBubble(
    message: Message,
    isOwn: Boolean,
    modifier: Modifier = Modifier,
    showSender: Boolean = true,
) {
    val maxWidth = (LocalConfiguration.current.screenWidthDp * 0.78f).dp
    val shape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (isOwn) 18.dp else 5.dp,
        bottomEnd = if (isOwn) 5.dp else 18.dp,
    )
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = if (isOwn) Alignment.End else Alignment.Start,
    ) {
        if (showSender) {
            Text(
                text = if (isOwn) "You · ${message.senderUsername}" else message.senderUsername,
                color = if (isOwn) Lavender else senderColor(message.senderUsername),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 3.dp),
            )
        }
        Box(
            modifier = Modifier
                .widthIn(max = maxWidth)
                .clip(shape)
                .then(
                    if (isOwn) {
                        Modifier.background(Brush.linearGradient(listOf(BubbleOwnStart, BubbleOwnEnd)))
                    } else {
                        Modifier
                            .background(BubbleOther)
                            .border(1.dp, OutlineSoft, shape)
                    }
                )
                .padding(horizontal = 13.dp, vertical = 9.dp)
        ) {
            Column {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                    color = TextPrimary,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = buildString {
                        append(formatMessageTime(message.createdAt))
                        if (message.pending) append(" · sending…")
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (isOwn) Color.White.copy(alpha = 0.75f) else LavenderMuted,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }
}

/** Message input with a 300-character limit and a send button. */
@Composable
fun ChatInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hint: String = "Message the squad…",
) {
    val canSend = enabled && value.isNotBlank()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = CardElevated,
        border = BorderStroke(1.dp, if (enabled) OutlinePurple else OutlineSoft),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 9.dp, bottom = 9.dp)
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = hint,
                        color = LavenderMuted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = { onValueChange(it.take(MAX_MESSAGE_LENGTH)) },
                    enabled = enabled,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                    cursorBrush = SolidColor(PrimaryPurple),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (value.length > 240) {
                Text(
                    text = "${value.length}/$MAX_MESSAGE_LENGTH",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (value.length >= MAX_MESSAGE_LENGTH) ErrorRed else LavenderMuted,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 15.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
            FilledIconButton(
                onClick = onSend,
                enabled = canSend,
                modifier = Modifier.size(42.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = PrimaryPurpleDeep,
                    contentColor = Color.White,
                    disabledContainerColor = OutlineSoft,
                    disabledContentColor = LavenderMuted,
                ),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send message",
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
fun ErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ErrorContainer,
        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = ErrorRed,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = message,
                color = OnErrorContainer,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            if (onRetry != null) {
                TextButton(onClick = onRetry) {
                    Text("Retry", color = Lavender, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun LoadingState(
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(
            color = PrimaryPurple,
            strokeWidth = 3.dp,
            modifier = Modifier.size(34.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(text = label, color = LavenderMuted, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun EmptyState(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(CardElevated)
                .border(1.dp, OutlineSoft, RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_chat),
                contentDescription = null,
                tint = PrimaryPurple,
                modifier = Modifier.size(30.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = LavenderMuted,
            textAlign = TextAlign.Center,
        )
    }
}
