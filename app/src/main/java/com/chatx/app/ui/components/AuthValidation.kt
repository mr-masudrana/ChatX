package com.chatx.app.ui.components

import android.util.Patterns

const val MIN_PASSWORD_LENGTH = 6

fun isValidEmail(value: String): Boolean =
    Patterns.EMAIL_ADDRESS.matcher(value).matches()
