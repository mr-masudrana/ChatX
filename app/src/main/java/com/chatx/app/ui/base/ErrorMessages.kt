package com.chatx.app.ui.base

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Turns a raw exception into a short message that is safe and useful to show to the user.
 * Raw server or library messages are never shown directly, because they can expose internals.
 */
fun Throwable.toUserMessage(fallback: String): String {
    val text = (message ?: "").lowercase()
    val type = this::class.simpleName.orEmpty()

    return when {
        this is UnknownHostException ||
            this is ConnectException ||
            this is SocketTimeoutException ||
            type.contains("Timeout", ignoreCase = true) ||
            "unable to resolve host" in text ->
            "No connection. Check your internet and try again."

        "invalid login credentials" in text -> "Incorrect email or password."
        "already registered" in text || "already been registered" in text ->
            "This email is already registered."
        "email not confirmed" in text -> "Please verify your email first."

        "expired" in text && ("token" in text || "otp" in text || "code" in text) ->
            "That code is invalid or has expired."
        "otp" in text && "invalid" in text -> "That code is invalid or has expired."

        "messaging is blocked" in text -> "You can't send messages in this chat."
        "sending too fast" in text -> "You are sending too fast. Please wait a moment."

        "rate limit" in text || "too many" in text -> "Too many attempts. Please wait a moment and try again."
        "sending" in text && "email" in text -> "We couldn't send the email. Please try again later."

        "same password" in text || "different from the old password" in text ->
            "The new password must be different from the old one."
        "weak" in text || "password should be" in text -> "Please choose a stronger password."

        "not signed in" in text || "jwt" in text || "refresh_token" in text ->
            "Your session has expired. Please log in again."
        "permission denied" in text || "row-level security" in text ->
            "You don't have permission to do that."
        "user not found" in text -> "User not found."

        else -> fallback
    }
}
