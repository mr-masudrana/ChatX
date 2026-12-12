package com.chatx.app.data.crypto

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

// Plain Kotlin Base64 (standard alphabet, padded, no line breaks), the same text format as
// android.util.Base64.NO_WRAP, so stored values stay readable. Unlike the Android class it
// also works in JVM unit tests.

@OptIn(ExperimentalEncodingApi::class)
internal fun encodeB64(bytes: ByteArray): String = Base64.Default.encode(bytes)

@OptIn(ExperimentalEncodingApi::class)
internal fun decodeB64(text: String): ByteArray = Base64.Default.decode(text)
