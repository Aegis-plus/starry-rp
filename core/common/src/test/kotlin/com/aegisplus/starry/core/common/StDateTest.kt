package com.aegisplus.starry.core.common

import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StDateTest {
    @Test
    fun formatsLikeSillyTavern() {
        val instant = Instant.parse("2026-12-20T10:30:05Z")
        assertEquals("2026-12-20@10h30m05s", StDate.format(instant, ZoneOffset.UTC))
    }

    @Test
    fun roundTrips() {
        val instant = Instant.parse("2026-01-02T03:04:05Z")
        val text = StDate.format(instant, ZoneOffset.UTC)
        assertEquals(instant, StDate.parseOrNull(text, ZoneOffset.UTC))
    }

    @Test
    fun invalidReturnsNull() {
        assertNull(StDate.parseOrNull("not a date"))
    }
}
