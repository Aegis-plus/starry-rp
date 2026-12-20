package com.aegisplus.starry.core.llm

import com.aegisplus.starry.core.llm.internal.PROMPT_PLACEHOLDER
import com.aegisplus.starry.core.llm.internal.PromptNames
import com.aegisplus.starry.core.llm.internal.SseEvent
import com.aegisplus.starry.core.llm.internal.SseParser
import com.aegisplus.starry.core.llm.internal.WireMessage
import com.aegisplus.starry.core.llm.internal.convertClaudeMessages
import com.aegisplus.starry.core.llm.internal.convertTextCompletionPrompt
import com.aegisplus.starry.core.llm.internal.extractErrorMessage
import com.aegisplus.starry.core.llm.internal.mergeMessages
import com.aegisplus.starry.core.llm.internal.redactHeaders
import com.aegisplus.starry.core.llm.internal.redactUrl
import com.aegisplus.starry.core.llm.internal.trimV1
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ParsingTest {
    private fun parse(vararg lines: String): List<SseEvent> {
        val parser = SseParser()
        return lines.mapNotNull { parser.feed(it) } + listOfNotNull(parser.finish())
    }

    @Test fun `sse parser joins data lines and keeps event type`() {
        assertEquals(
            listOf(SseEvent("content_block_delta", "{\"a\":1}"), SseEvent(null, "line1\nline2"), SseEvent(null, "[DONE]")),
            parse("event: content_block_delta", "data: {\"a\":1}", "", ": keep-alive comment", "", "data: line1", "data:line2", "", "data: [DONE]"),
        )
    }

    @Test fun `sse parser skips events without data and ignores unknown fields`() {
        assertEquals(emptyList(), parse("event: ping", "", "id: 3", "retry: 1000", ""))
    }

    @Test fun `merge messages strict adds placeholders`() {
        val names = PromptNames(charName = "Bot", userName = "Me")
        val merged = mergeMessages(
            listOf(WireMessage("system", "Sys"), WireMessage("assistant", "Hi", name = "Bot"), WireMessage("system", "Note")),
            names, strict = true, placeholders = true,
        )
        assertEquals(
            listOf(
                WireMessage("system", "Sys"),
                WireMessage("user", PROMPT_PLACEHOLDER),
                WireMessage("assistant", "Bot: Hi"),
                WireMessage("user", "Note"),
            ),
            merged,
        )
        assertEquals(listOf(WireMessage("user", PROMPT_PLACEHOLDER)), mergeMessages(emptyList(), names))
    }

    @Test fun `claude conversion keeps empty system list placeholder`() {
        val prompt = convertClaudeMessages(listOf(WireMessage("system", "Only system")), "", useSysPrompt = true, PromptNames())
        assertEquals(listOf("Only system"), prompt.systemPrompt)
        assertEquals("user", prompt.messages.single().role)
        assertEquals(listOf(PROMPT_PLACEHOLDER), prompt.messages.single().texts)
    }

    @Test fun `text completion prompt from chat messages`() {
        assertEquals(
            "System: Be nice\nexample_user: Hi\nuser: Hello\nassistant:",
            convertTextCompletionPrompt(
                listOf(WireMessage("system", "Be nice"), WireMessage("system", "Hi", "example_user"), WireMessage("user", "Hello")),
            ),
        )
    }

    @Test fun `error message extraction`() {
        assertEquals("bad", extractErrorMessage("""{"error":{"message":"bad"}}"""))
        assertEquals("nope", extractErrorMessage("""{"error":"nope"}"""))
        assertEquals("missing", extractErrorMessage("""{"detail":"missing"}"""))
        assertEquals("<html>oops</html>", extractErrorMessage("<html>oops</html>"))
        assertEquals("", extractErrorMessage("  "))
    }

    @Test fun `redaction hides secrets`() {
        assertEquals(
            mapOf("Authorization" to "***", "x-api-key" to "***", "X-Goog-Api-Key" to "***", "X-Title" to "Starry"),
            redactHeaders(mapOf("Authorization" to "Bearer k", "x-api-key" to "k", "X-Goog-Api-Key" to "k", "X-Title" to "Starry")),
        )
        assertEquals("https://h/v1beta/models?key=***&pageSize=1", redactUrl("https://h/v1beta/models?key=AIzaSECRET&pageSize=1"))
    }

    @Test fun `trimV1 like ST`() {
        assertEquals("http://127.0.0.1:5000", trimV1("http://127.0.0.1:5000/v1/"))
        assertEquals("http://127.0.0.1:5000", trimV1("http://127.0.0.1:5000"))
    }

    @Test fun `url security classification`() {
        assertEquals(UrlSecurity.Encrypted, UrlSecurity.of("https://api.openai.com/v1"))
        assertEquals(UrlSecurity.CleartextLocal, UrlSecurity.of("http://192.168.1.20:5001"))
        assertEquals(UrlSecurity.CleartextLocal, UrlSecurity.of("http://10.0.2.2:8080"))
        assertEquals(UrlSecurity.CleartextLocal, UrlSecurity.of("http://172.20.0.5"))
        assertEquals(UrlSecurity.CleartextLocal, UrlSecurity.of("http://localhost:11434"))
        assertEquals(UrlSecurity.CleartextLocal, UrlSecurity.of("http://desktop.local:5000"))
        assertEquals(UrlSecurity.CleartextLocal, UrlSecurity.of("http://[::1]:5000"))
        assertEquals(UrlSecurity.CleartextLocal, UrlSecurity.of("http://100.101.102.103:5000"))
        assertEquals(UrlSecurity.CleartextPublic, UrlSecurity.of("http://172.32.0.1"))
        assertEquals(UrlSecurity.CleartextPublic, UrlSecurity.of("http://example.com"))
        assertEquals(UrlSecurity.Invalid, UrlSecurity.of("ftp://x"))
        assertEquals(UrlSecurity.Invalid, UrlSecurity.of("not a url"))
        assertNull(null)
    }
}
