package com.chatx.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthValidationTest {

    @Test
    fun minPasswordLengthIsEight() {
        assertEquals(8, MIN_PASSWORD_LENGTH)
    }

    @Test
    fun validEmails() {
        assertTrue(isValidEmail("user@example.com"))
        assertTrue(isValidEmail("first.last+tag@mail.example.co.uk"))
    }

    @Test
    fun invalidEmails() {
        assertFalse(isValidEmail(""))
        assertFalse(isValidEmail("no-at-sign.com"))
        assertFalse(isValidEmail("user@"))
        assertFalse(isValidEmail("user@example"))
        assertFalse(isValidEmail("user @example.com"))
    }
}
