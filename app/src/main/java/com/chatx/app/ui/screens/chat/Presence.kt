package com.chatx.app.ui.screens.chat

import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A user counts as online if their last heartbeat is newer than this. */
private const val ONLINE_WINDOW_SECONDS = 120L

/**
 * "Online", "last seen today at 9:45 PM", "last seen yesterday at ...", or
 * "last seen 3 Dec 2026 at ...". Null when the other person has never been seen.
 */
fun presenceLabel(
    lastSeenAt: String?,
    now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())
): String? {
    val seen = lastSeenAt?.let { parseCreatedAt(it) } ?: return null

    if (Duration.between(seen, now).seconds < ONLINE_WINDOW_SECONDS) return "Online"

    val time = seen.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))
    val day = seen.toLocalDate()
    val today = now.toLocalDate()
    return when (day) {
        today -> "last seen today at $time"
        today.minusDays(1) -> "last seen yesterday at $time"
        else -> "last seen ${day.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))} at $time"
    }
}
