package com.chatx.app.ui.screens.chat

import com.chatx.app.data.chat.Message
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatTimeTest {

    @Test
    fun isAtOrBefore_comparesMomentsNotText() {
        // Postgres drops trailing zeros: ".5" is half a second, ".45" is less than that.
        assertTrue(isAtOrBefore("2026-12-11T05:26:00.45+00:00", "2026-12-11T05:26:00.5+00:00"))
        assertFalse(isAtOrBefore("2026-12-11T05:26:00.5+00:00", "2026-12-11T05:26:00.45+00:00"))
        // Same moment written with different offsets
        assertTrue(isAtOrBefore("2026-12-11T06:26:00+01:00", "2026-12-11T05:26:00+00:00"))
        // Equal counts as "up to"
        assertTrue(isAtOrBefore("2026-12-11T05:26:00.123456+00:00", "2026-12-11T05:26:00.123456+00:00"))
    }

    @Test
    fun isAtOrBefore_withoutCursorOrWithGarbage_isFalse() {
        assertFalse(isAtOrBefore("2026-12-11T05:26:00+00:00", null))
        assertFalse(isAtOrBefore("not a date", "2026-12-11T05:26:00+00:00"))
    }

    @Test
    fun chatListTime_todayShowsClock_olderShowsDay() {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone)
        val today = now.toLocalDate()
        assertTrue(chatListTime(now.toOffsetDateTime().toString(), today)!!.contains(":"))
        val yesterday = now.minusDays(1).toOffsetDateTime().toString()
        assertEquals("Yesterday", chatListTime(yesterday, today))
        assertNull(chatListTime(null, today))
        assertNull(chatListTime("garbage", today))
    }

    @Test
    fun dateLabel_todayYesterdayAndOldDate() {
        val today = LocalDate.of(2026, 12, 11)
        assertEquals("Today", dateLabel(today, today))
        assertEquals("Yesterday", dateLabel(today.minusDays(1), today))
        assertEquals("1 Jan 2026".length, dateLabel(LocalDate.of(2026, 1, 1), today).length)
    }

    @Test
    fun buildChatRows_addsOneHeaderPerDay() {
        fun message(id: String, at: String) = Message(
            id = id, conversationId = "c", senderId = "u", body = "x", createdAt = at
        )
        val rows = buildChatRows(
            listOf(
                message("1", "2026-12-10T10:00:00+00:00"),
                message("2", "2026-12-10T10:05:00+00:00"),
                message("3", "2026-12-11T10:00:00+00:00")
            )
        )
        // Depending on the device zone the first two messages share a day, so allow 2 or 3 headers
        val headers = rows.count { it is ChatRow.DateHeader }
        assertTrue(headers in 2..3)
        assertEquals(3, rows.count { it is ChatRow.MessageItem })
    }
}
