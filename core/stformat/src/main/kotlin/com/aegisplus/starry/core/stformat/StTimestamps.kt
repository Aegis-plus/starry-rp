package com.aegisplus.starry.core.stformat

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * Timestamps as SillyTavern writes and reads them in chat files.
 * - New messages: ISO 8601 with milliseconds (`getMessageTimeStamp()` = `Date.toISOString()`).
 * - File names / `create_date`: `humanizedDateTime()` = `2026-12-20@10h30m00s123ms` (local time).
 * - Reading accepts every form `parseTimestamp()` in `public/scripts/utils.js` accepts.
 */
object StTimestamps {
    private val iso = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)
    private val humanized = DateTimeFormatter.ofPattern("yyyy-MM-dd'@'HH'h'mm'm'ss's'SSS'ms'", Locale.ROOT)

    private val humanizedMs = Regex("""(\d{4})-(\d{1,2})-(\d{1,2})@(\d{1,2})h(\d{1,2})m(\d{1,2})s(\d{1,3})ms""")
    private val humanizedNoMs = Regex("""(\d{4})-(\d{1,2})-(\d{1,2})@(\d{1,2})h(\d{1,2})m(\d{1,2})s""")
    private val humanizedSpaced = Regex("""(\d{4})-(\d{1,2})-(\d{1,2}) @(\d{1,2})h (\d{1,2})m (\d{1,2})s (\d{1,3})ms""")
    private val meridiem = Regex("""(\w+)\s(\d{1,2}),\s(\d{4})\s(\d{1,2}):(\d{1,2})(am|pm)""", RegexOption.IGNORE_CASE)
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    /** JavaScript `Date.toISOString()`: `2026-12-20T10:30:00.000Z`. */
    fun toIso(instant: Instant): String = iso.format(instant)

    /** ST `humanizedDateTime()` in [zone]. */
    fun humanized(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
        humanized.format(instant.atZone(zone))

    /** Parses a JSON timestamp value's text (ISO, unix millis, humanized, "June 19, 2023 2:20pm"). */
    fun parse(text: String?, zone: ZoneId = ZoneId.systemDefault()): Instant? {
        val value = text?.trim().orEmpty()
        if (value.isEmpty()) return null
        if (value.all { it.isDigit() }) return value.toLongOrNull()?.let(Instant::ofEpochMilli)
        value.toDoubleOrNull()?.let { if (it >= 0 && it.isFinite()) return Instant.ofEpochMilli(it.toLong()) }
        parseIso(value, zone)?.let { return it }

        meridiem.find(value)?.let { m ->
            val (monthName, day, year, hour, minute, ampm) = m.destructured
            val month = months.indexOf(monthName.take(3).lowercase()) + 1
            if (month == 0) return null
            val h = hour.toInt() % 12 + if (ampm.equals("pm", ignoreCase = true)) 12 else 0
            return runCatching {
                LocalDateTime.of(year.toInt(), month, day.toInt(), h, minute.toInt()).atZone(zone).toInstant()
            }.getOrNull()
        }
        // ST converts the humanized form to an ISO string ending in "Z" (UTC)
        for (regex in listOf(humanizedMs, humanizedNoMs, humanizedSpaced)) {
            val m = regex.find(value) ?: continue
            val g = m.groupValues
            val ms = g.getOrNull(7)?.takeIf { it.isNotEmpty() }?.padStart(3, '0')?.toInt() ?: 0
            return runCatching {
                LocalDateTime.of(g[1].toInt(), g[2].toInt(), g[3].toInt(), g[4].toInt(), g[5].toInt(), g[6].toInt(), ms * 1_000_000)
                    .toInstant(ZoneOffset.UTC)
            }.getOrNull()
        }
        return null
    }

    private fun parseIso(value: String, zone: ZoneId): Instant? {
        try {
            return OffsetDateTime.parse(value, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant()
        } catch (_: DateTimeParseException) {
        }
        try {
            return LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME).atZone(zone).toInstant()
        } catch (_: DateTimeParseException) {
        }
        return null
    }
}
