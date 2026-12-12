package com.chatx.app.ui.base

import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorMessagesTest {

    private val fallback = "fallback"

    @Test
    fun networkErrors() {
        assertEquals(
            "No connection. Check your internet and try again.",
            UnknownHostException("x").toUserMessage(fallback)
        )
    }

    @Test
    fun knownAuthErrors() {
        assertEquals("Incorrect email or password.", Exception("Invalid login credentials").toUserMessage(fallback))
        assertEquals("This email is already registered.", Exception("User already registered").toUserMessage(fallback))
        assertEquals("That code is invalid or has expired.", Exception("Token has expired or is invalid").toUserMessage(fallback))
        assertEquals(
            "Too many attempts. Please wait a moment and try again.",
            Exception("email rate limit exceeded").toUserMessage(fallback)
        )
    }

    @Test
    fun blockAndSpeedLimitErrors() {
        assertEquals("You can't send messages in this chat.", Exception("Messaging is blocked").toUserMessage(fallback))
        assertEquals("You are sending too fast. Please wait a moment.", Exception("Sending too fast").toUserMessage(fallback))
    }

    @Test
    fun unknownErrorsNeverLeakRawMessage() {
        val result = Exception("Failing row contains (secret message body)").toUserMessage(fallback)
        assertEquals(fallback, result)
    }
}
