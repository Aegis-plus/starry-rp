package com.aegisplus.starry.core.prompt.macro

import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MacrosTest {
    private val now = ZonedDateTime.of(2026, 12, 20, 15, 5, 9, 0, ZoneOffset.UTC)

    private fun macros(
        chat: List<MacroChatMessage> = emptyList(),
        vars: MacroVariables = MacroVariables(),
    ) = Macros(
        names = MacroNames(user = "Alex", char = "Astra", group = "Astra", groupNotMuted = "Astra", notChar = "Alex"),
        cardFields = CharacterFields(
            charPrompt = { "" },
            charInstruction = { "" },
            description = { "A star guide." },
            personality = { "kind" },
            scenario = { "" },
            persona = { "Alex is curious." },
            mesExamplesRaw = { "" },
            version = { "1.0" },
            charDepthPrompt = { "" },
            creatorNotes = { "" },
            firstMessage = { "Hello!" },
            alternateGreetings = { listOf("Hi again!") },
        ),
        state = MacroState(chat = chat, localVariables = vars, now = now, chatId = "Astra - 2026-12-20@15h05m09s", random = Random(1)),
        model = "gpt-4o",
    )

    @Test fun names_and_card_fields() {
        val m = macros()
        assertEquals("Alex talks to Astra: A star guide. (kind)", m.substitute("{{user}} talks to {{char}}: {{description}} ({{personality}})"))
        assertEquals("Alex talks to Astra", m.substitute("<USER> talks to <BOT>"))
        assertEquals("Hi again!", m.substitute("{{greeting::1}}"))
        assertEquals("gpt-4o 1.0", m.substitute("{{model}} {{charVersion}}"))
    }

    @Test fun case_insensitive_and_unknown_kept() {
        val m = macros()
        assertEquals("Astra {{unknownMacro}}", m.substitute("{{CHAR}} {{unknownMacro}}"))
    }

    @Test fun base_chat_replace_drops_card_fields() {
        assertEquals("Astra: ", macros().baseChatReplace("{{char}}: {{description}}"))
    }

    @Test fun utility_macros() {
        val m = macros()
        assertEquals("a\n\nb", m.substitute("a{{newline::2}}b"))
        assertEquals("ab", m.substitute("a{{noop}}b"))
        assertEquals("ab", m.substitute("a{{// a comment}}b"))
        assertEquals("cba", m.substitute("{{reverse::abc}}"))
        assertEquals("ab", m.substitute("a\n{{trim}}\nb"))
    }

    @Test fun time_macros() {
        val m = macros()
        assertEquals("3:05 PM", m.substitute("{{time}}"))
        assertEquals("December 20, 2026", m.substitute("{{date}}"))
        assertEquals("Sunday", m.substitute("{{weekday}}"))
        assertEquals("15:05 2026-12-20", m.substitute("{{isotime}} {{isodate}}"))
        assertEquals("5:05 PM", m.substitute("{{time::UTC+2}}"))
        assertEquals("2026/12/20 15:05:09", m.substitute("{{datetimeformat::YYYY/MM/DD HH:mm:ss}}"))
    }

    @Test fun chat_macros_and_idle() {
        val chat = listOf(
            MacroChatMessage("hi", isUser = true, isSystem = false, sendDate = Instant.parse("2026-12-20T13:00:00Z")),
            MacroChatMessage("hello", isUser = false, isSystem = false),
            MacroChatMessage("how are you", isUser = true, isSystem = false),
        )
        val m = macros(chat)
        assertEquals("how are you|how are you|hello", m.substitute("{{lastMessage}}|{{lastUserMessage}}|{{lastCharMessage}}"))
        assertEquals("2 hours", m.substitute("{{idle_duration}}"))
    }

    @Test fun variables_and_if() {
        val m = macros()
        assertEquals("", m.substitute("{{setvar::mood::happy}}"))
        assertEquals("happy", m.substitute("{{getvar::mood}}"))
        assertEquals("yes", m.substitute("{{if .mood}}yes{{else}}no{{/if}}"))
        assertEquals("no", m.substitute("{{if .missing}}yes{{else}}no{{/if}}"))
        assertEquals("1", m.substitute("{{incvar::n}}"))
        assertEquals("# D\nA star guide.", m.substitute("{{if description}}# D\n{{description}}{{/if}}"))
    }

    @Test fun pick_is_stable_and_random_in_list() {
        val m = macros()
        val first = m.substitute("{{pick::a::b::c::d}}")
        repeat(3) { assertEquals(first, m.substitute("{{pick::a::b::c::d}}")) }
        assertTrue(m.substitute("{{random::x,y,z}}") in setOf("x", "y", "z"))
    }

    @Test fun original_once() {
        assertEquals("base + ", macros().substitute("{{original}} + {{original}}", original = "base"))
    }
}
