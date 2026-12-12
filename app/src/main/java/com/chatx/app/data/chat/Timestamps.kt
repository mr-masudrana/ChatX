package com.chatx.app.data.chat

import java.time.OffsetDateTime

/**
 * True if two server timestamps name the same moment, even if written differently
 * (for example "Z" versus "+00:00", or different fraction digits). Falls back to plain
 * text comparison when a value cannot be parsed. Two nulls are equal.
 */
fun sameInstant(a: String?, b: String?): Boolean {
    if (a == null || b == null) return a == b
    if (a == b) return true
    return try {
        OffsetDateTime.parse(a).toInstant() == OffsetDateTime.parse(b).toInstant()
    } catch (e: Exception) {
        false
    }
}
