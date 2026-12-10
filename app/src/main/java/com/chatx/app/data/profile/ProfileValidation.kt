package com.chatx.app.data.profile

const val MAX_DISPLAY_NAME_LENGTH = 50
const val MAX_BIO_LENGTH = 140
const val MAX_USERNAME_LENGTH = 20

private val usernameRegex = Regex("^[a-z0-9_]{3,20}$")

/** Keeps only the characters allowed in a username: a-z, 0-9 and underscore. */
fun sanitizeUsernameInput(raw: String): String =
    raw.lowercase()
        .filter { it in 'a'..'z' || it in '0'..'9' || it == '_' }
        .take(MAX_USERNAME_LENGTH)

fun isValidUsername(value: String): Boolean = usernameRegex.matches(value)
