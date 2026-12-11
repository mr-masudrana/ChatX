package com.chatx.app.ui.components

const val MIN_PASSWORD_LENGTH = 8

private val emailRegex =
    Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9\\-]+(\\.[A-Za-z0-9\\-]+)*\\.[A-Za-z]{2,}$")

fun isValidEmail(value: String): Boolean = emailRegex.matches(value)
