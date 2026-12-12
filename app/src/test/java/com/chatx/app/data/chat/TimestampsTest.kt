package com.chatx.app.data.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimestampsTest {
    @Test fun nullsAreEqual() = assertTrue(sameInstant(null, null))

    @Test fun nullAndValueDiffer() {
        assertFalse(sameInstant(null, "2026-12-12T10:00:00Z"))
        assertFalse(sameInstant("2026-12-12T10:00:00Z", null))
    }

    @Test fun sameTextIsEqual() = assertTrue(sameInstant("2026-12-12T10:00:00Z", "2026-12-12T10:00:00Z"))

    @Test fun zAndOffsetFormsAreEqual() =
        assertTrue(sameInstant("2026-12-12T10:00:00Z", "2026-12-12T10:00:00+00:00"))

    @Test fun differentFractionDigitsAreEqual() =
        assertTrue(sameInstant("2026-12-12T10:00:00.5Z", "2026-12-12T10:00:00.500000+00:00"))

    @Test fun differentMomentsDiffer() =
        assertFalse(sameInstant("2026-12-12T10:00:00Z", "2026-12-12T10:00:01Z"))

    @Test fun otherOffsetSameMomentIsEqual() =
        assertTrue(sameInstant("2026-12-12T16:00:00+06:00", "2026-12-12T10:00:00Z"))

    @Test fun unparsableFallsBackToText() {
        assertTrue(sameInstant("garbage", "garbage"))
        assertFalse(sameInstant("garbage", "other"))
    }
}
