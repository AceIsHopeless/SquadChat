package com.squadchat.app.ui.util

import androidx.compose.ui.graphics.Color
import com.squadchat.app.ui.theme.SenderAce
import com.squadchat.app.ui.theme.SenderDark
import com.squadchat.app.ui.theme.SenderLooter
import com.squadchat.app.ui.theme.SenderOther
import com.squadchat.app.ui.theme.SenderSankzi
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
private val dayFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())
private val dayYearFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())
private val shortDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())

private fun localDate(epochMillis: Long): LocalDate =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate()

/** "21:04" */
fun formatTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(timeFormatter)

/** "Today", "Yesterday", "Mon, Dec 15" or "Dec 15, 2025" for day section headers. */
fun formatDayLabel(epochMillis: Long, now: Long = System.currentTimeMillis()): String {
    val date = localDate(epochMillis)
    val today = localDate(now)
    return when {
        date == today -> "Today"
        date == today.minusDays(1) -> "Yesterday"
        date.year == today.year -> date.format(dayFormatter)
        else -> date.format(dayYearFormatter)
    }
}

/** "21:04" for today, "Dec 15, 21:04" for older messages. */
fun formatMessageTime(epochMillis: Long, now: Long = System.currentTimeMillis()): String {
    val date = localDate(epochMillis)
    val today = localDate(now)
    return if (date == today) {
        formatTime(epochMillis)
    } else {
        "${date.format(shortDateFormatter)}, ${formatTime(epochMillis)}"
    }
}

/** Accent color for a squad member's name. */
fun senderColor(username: String): Color = when (username.trim().lowercase()) {
    "ace" -> SenderAce
    "looter" -> SenderLooter
    "dark" -> SenderDark
    "sankzi" -> SenderSankzi
    else -> SenderOther
}
