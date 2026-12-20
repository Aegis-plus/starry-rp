package com.aegisplus.starry.core.common

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * SillyTavern writes chat file names and `create_date` as `2026-12-20@10h30m00s`
 * (local time). This formats and parses that "humanized" form.
 */
object StDate {
    private val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'@'HH'h'mm'm'ss's'")

    fun format(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
        formatter.format(instant.atZone(zone))

    fun parseOrNull(text: String, zone: ZoneId = ZoneId.systemDefault()): Instant? =
        runCatching {
            java.time.LocalDateTime.parse(text.trim(), formatter).atZone(zone).toInstant()
        }.getOrNull()
}
