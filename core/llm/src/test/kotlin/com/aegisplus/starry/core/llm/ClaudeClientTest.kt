package com.aegisplus.starry.core.llm

import com.aegisplus.starry.core.model.ApiProvider
import com.aegisplus.starry.core.model.PromptMessage
import com.aegisplus.starry.core.model.Role
import com.aegisplus.starry.core.model.SamplerSettings
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClaudeClientTest {
    private lateinit var server: MockWebServer
    private val client = DefaultLlmClient()

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() {
        server.shutdown()
    }

    private fun claudeSse(vararg events: Pair<String, String>) =
        events.joinToString("") { (type, data) -> "event: $type\ndata: $data\n\n" }

    private val streamBody = claudeSse(
        "message_start" to """{"type":"message_start","message":{"id":"msg_1","usage":{"input_tokens":25,"output_tokens":1}}}""",
        "content_block_start" to """{"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":""}}""",
        "content_block_delta" to """{"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"Pondering"}}""",
        "ping" to """{"type": "ping"}""",
        "content_block_delta" to """{"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"I am "}}""",
        "content_block_delta" to """{"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"Seraphina."}}""",
        "message_delta" to """{"type":"message_delta","delta":{"stop_reason":"end_turn","stop_sequence":null},"usage":{"output_tokens":15}}""",
        "message_stop" to """{"type":"message_stop"}""",
    )

    @Test fun `request without system prompt turns system messages into user turns`() {
        server.enqueue(MockResponse().sseBody(streamBody))
        val events = client.collect(conn(ApiProvider.Claude, server.base("/v1"), model = "claude-3-5-sonnet-20241022"), chatRequest())
        assertEquals("I am Seraphina.", events.text())
        assertEquals("Pondering", events.reasoning())
        assertEquals(StreamEvent.Usage(25, 15), events.filterIsInstance<StreamEvent.Usage>().single())
        assertEquals(StreamEvent.Done("end_turn"), events.last())

        val recorded = server.takeRequest()
        assertEquals("/v1/messages", recorded.path)
        assertEquals(TEST_KEY, recorded.getHeader("x-api-key"))
        assertEquals("2023-06-01", recorded.getHeader("anthropic-version"))
        assertEquals("output-128k-2025-02-19,context-1m-2025-08-07", recorded.getHeader("anthropic-beta"))
        assertEquals(null, recorded.getHeader("Authorization"))
        val expected = Json.parseToJsonElement(
            """
            {"messages":[{"role":"user","content":[
                {"type":"text","text":"You are Seraphina."},
                {"type":"text","text":"User: Hi there"},
                {"type":"text","text":"Seraphina: Hello, traveler"},
                {"type":"text","text":"Who are you?"}]}],
             "model":"claude-3-5-sonnet-20241022","max_tokens":300,"stop_sequences":[],
             "temperature":1,"top_p":1,"top_k":0,"stream":true}
            """,
        )
        assertEquals(expected, recorded.json())
    }

    @Test fun `system prompt, prefill and merging`() {
        server.enqueue(MockResponse().sseBody(streamBody))
        val messages = sampleMessages + listOf(
            PromptMessage(Role.Assistant, "Hello."),
            PromptMessage(Role.Assistant, "Again."),
        )
        client.collect(
            conn(ApiProvider.Claude, server.base("/v1"), model = "claude-3-7-sonnet-latest", useSystemPrompt = true),
            chatRequest(messages = messages, prefill = "Sure thing:  ", sampler = SamplerSettings(stopStrings = listOf("\nUser:"))),
        )
        val body = server.takeRequest().json()
        assertEquals(
            """[{"type":"text","text":"You are Seraphina."},{"type":"text","text":"User: Hi there"},""" +
                """{"type":"text","text":"Seraphina: Hello, traveler"}]""",
            body["system"].toString(),
        )
        assertEquals(
            """[{"role":"user","content":[{"type":"text","text":"Who are you?"}]},""" +
                """{"role":"assistant","content":[{"type":"text","text":"Hello."},{"type":"text","text":"Again."},""" +
                """{"type":"text","text":"Sure thing:"}]}]""",
            body["messages"].toString(),
        )
        assertEquals("""["\nUser:"]""", body["stop_sequences"].toString())
    }

    @Test fun `sampling limits follow ST model rules`() {
        server.enqueue(MockResponse().sseBody(streamBody))
        client.collect(conn(ApiProvider.Claude, server.base(), model = "claude-sonnet-4-5"), chatRequest())
        val limited = server.takeRequest().json()
        assertTrue("temperature" in limited && "top_p" !in limited)

        server.enqueue(MockResponse().sseBody(streamBody))
        client.collect(conn(ApiProvider.Claude, server.base(), model = "claude-opus-4-7"), chatRequest(prefill = "Ok"))
        val none = server.takeRequest().json()
        assertFalse("temperature" in none || "top_p" in none || "top_k" in none)
        // No-prefill models: trailing assistant message becomes a user message.
        assertTrue(none["messages"].toString().endsWith("""{"role":"user","content":[{"type":"text","text":"Ok"}]}]"""))
    }

    @Test fun `non streaming parses content blocks`() {
        server.enqueue(
            jsonResponse(
                """{"type":"message","content":[{"type":"thinking","thinking":"Hmm"},{"type":"text","text":"Hi!"}],
                   "stop_reason":"max_tokens","usage":{"input_tokens":3,"output_tokens":4}}""",
            ),
        )
        val events = client.collect(conn(ApiProvider.Claude, server.base()), chatRequest(streaming = false))
        assertEquals(
            listOf(StreamEvent.Reasoning("Hmm"), StreamEvent.Text("Hi!"), StreamEvent.Usage(3, 4), StreamEvent.Done("max_tokens")),
            events,
        )
    }

    @Test fun `stream error event is thrown`() {
        server.enqueue(
            MockResponse().sseBody(
                claudeSse("error" to """{"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}"""),
            ),
        )
        val e = assertFailsWith<LlmException> { client.collect(conn(ApiProvider.Claude, server.base()), chatRequest()) }
        assertEquals("Overloaded", e.message)
    }

    @Test fun `http error message from anthropic`() {
        server.enqueue(jsonResponse("""{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}""", 401))
        val e = assertFailsWith<LlmException> { client.collect(conn(ApiProvider.Claude, server.base()), chatRequest()) }
        assertEquals("HTTP 401: invalid x-api-key", e.message)
    }

    @Test fun `lists models with pagination`() {
        server.enqueue(jsonResponse("""{"data":[{"id":"claude-a","display_name":"Claude A"}],"has_more":true,"last_id":"claude-a"}"""))
        server.enqueue(jsonResponse("""{"data":[{"id":"claude-b","display_name":"Claude B"}],"has_more":false}"""))
        val models = runBlocking { client.listModels(conn(ApiProvider.Claude, server.base("/v1"))) }
        assertEquals(listOf("claude-a", "claude-b"), models.map { it.id })
        assertEquals("/v1/models?limit=1000", server.takeRequest().path)
        val second = server.takeRequest()
        assertEquals("/v1/models?limit=1000&after_id=claude-a", second.path)
        assertEquals(TEST_KEY, second.getHeader("x-api-key"))
    }
}
