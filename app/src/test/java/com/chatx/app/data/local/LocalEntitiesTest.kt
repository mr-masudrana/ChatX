package com.chatx.app.data.local

import com.chatx.app.data.chat.Message
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalEntitiesTest {

    private val message = Message(
        id = "m1",
        conversationId = "c1",
        senderId = "s1",
        body = "hello",
        createdAt = "2026-01-01T10:00:00.5+00:00"
    )

    @Test
    fun roundTripKeepsEveryField() {
        assertEquals(message, message.toLocal("owner").toMessage())
    }

    @Test
    fun localRowRecordsItsOwner() {
        assertEquals("owner", message.toLocal("owner").ownerId)
    }
}
