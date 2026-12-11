package com.chatx.app.data.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileValidationTest {

    @Test
    fun sanitize_lowercasesAndDropsIllegalCharacters() {
        assertEquals("ab_c1", sanitizeUsernameInput("Ab_C-1!"))
    }

    @Test
    fun sanitize_limitsLength() {
        assertEquals(MAX_USERNAME_LENGTH, sanitizeUsernameInput("a".repeat(50)).length)
    }

    @Test
    fun isValidUsername_acceptsAndRejects() {
        assertTrue(isValidUsername("abc"))
        assertTrue(isValidUsername("user_name_1"))
        assertFalse(isValidUsername("ab"))
        assertFalse(isValidUsername("a".repeat(21)))
        assertFalse(isValidUsername("Upper"))
        assertFalse(isValidUsername("has space"))
        assertFalse(isValidUsername("dash-ed"))
    }
}
