package com.aegisplus.starry.core.llm.internal

/** One Server-Sent Event. [event] is null for the default `message` type. */
internal data class SseEvent(val event: String?, val data: String)

/**
 * Line-based SSE parser, a port of SillyTavern's `EventSourceStream` (`public/scripts/sse-stream.js`):
 * `data:` lines are joined with `\n`, `event:` sets the type, comments (`:`) and other fields are
 * ignored, a blank line dispatches, an event with no data is skipped.
 */
internal class SseParser {
    private var eventType: String? = null
    private val data = StringBuilder()
    private var hasData = false

    /** Feeds one line (without its line terminator). Returns an event when [line] dispatches one. */
    fun feed(line: String): SseEvent? {
        if (line.isEmpty()) return dispatch()
        if (line.startsWith(":")) return null
        val colon = line.indexOf(':')
        val field = if (colon < 0) line else line.substring(0, colon)
        var value = if (colon < 0) "" else line.substring(colon + 1)
        if (value.startsWith(" ")) value = value.substring(1)
        when (field) {
            "event" -> eventType = value
            "data" -> {
                data.append(value).append('\n')
                hasData = true
            }
        }
        return null
    }

    /** Dispatches a pending event at end of stream (servers that omit the final blank line). */
    fun finish(): SseEvent? = dispatch()

    private fun dispatch(): SseEvent? {
        val type = eventType?.takeIf { it.isNotEmpty() }
        eventType = null
        if (!hasData) return null
        hasData = false
        val text = data.toString().removeSuffix("\n")
        data.setLength(0)
        return SseEvent(type, text)
    }
}
