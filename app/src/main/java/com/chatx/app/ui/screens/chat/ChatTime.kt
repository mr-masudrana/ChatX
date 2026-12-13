package com.chatx.app.ui.screens.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.chatx.app.data.chat.Message
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.TextStyle
import java.util.Locale

/** One row of the chat list: either a date header or a message. */
sealed interface ChatRow {
    data class DateHeader(val key: String, val label: String) : ChatRow
    data class MessageItem(val message: Message) : ChatRow
}

/** Parses a server `created_at` value (ISO 8601 with offset) into this device's time zone. */
fun parseCreatedAt(value: String): ZonedDateTime? = try {
    OffsetDateTime.parse(value).atZoneSameInstant(ZoneId.systemDefault())
} catch (e: DateTimeParseException) {
    null
}

/** The time of day, for example "14:05". Null if the value cannot be read. */
fun formatTime(createdAt: String): String? =
    parseCreatedAt(createdAt)?.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))

/** "Today", "Yesterday", the weekday for the last week, otherwise the full date. */
fun dateLabel(date: LocalDate, today: LocalDate): String = when {
    date == today -> "Today"
    date == today.minusDays(1) -> "Yesterday"
    date.isAfter(today.minusDays(7)) && date.isBefore(today) ->
        date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
    else -> date.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))
}

/** Chat list time: the clock time for today, otherwise "Yesterday", a weekday or a date. */
fun chatListTime(createdAt: String?, today: LocalDate = LocalDate.now(ZoneId.systemDefault())): String? {
    val time = createdAt?.let { parseCreatedAt(it) } ?: return null
    val date = time.toLocalDate()
    return if (date == today) time.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))
    else dateLabel(date, today)
}

/**
 * True if [createdAt] is the same moment as [cursor] or earlier. Compares real moments, not
 * text, so it stays right however the server formats fractions of a second.
 */
fun isAtOrBefore(createdAt: String, cursor: String?): Boolean {
    if (cursor == null) return false
    val a = parseCreatedAt(createdAt)?.toInstant() ?: return false
    val b = parseCreatedAt(cursor)?.toInstant() ?: return false
    return !a.isAfter(b)
}

/** Inserts a date header whenever the day changes between two messages. */
fun buildChatRows(messages: List<Message>): List<ChatRow> {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val rows = mutableListOf<ChatRow>()
    var lastDate: LocalDate? = null
    for (message in messages) {
        val date = parseCreatedAt(message.createdAt)?.toLocalDate()
        if (date != null && date != lastDate) {
            rows += ChatRow.DateHeader(key = "day-$date", label = dateLabel(date, today))
            lastDate = date
        }
        rows += ChatRow.MessageItem(message)
    }
    return rows
}

@Composable
fun DateHeaderChip(label: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .background(
                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
                    RoundedCornerShape(50)
                )
                .padding(horizontal = 14.dp, vertical = 5.dp)
        )
    }
}
