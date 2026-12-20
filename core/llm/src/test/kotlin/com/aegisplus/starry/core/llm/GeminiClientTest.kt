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

class GeminiClientTest {
    private lateinit var server: MockWebServer
    private val client = DefaultLlmClient()

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() {
        server.shutdown()
    }

    @Test fun `streaming request shape with system instruction`() {
        server.enqueue(
            MockResponse().sseBody(
                sse(
                    """{"candidates":[{"content":{"parts":[{"text":"Thinking...","thought":true}],"role":"model"}}]}""",
                    """{"candidates":[{"content":{"parts":[{"text":"Hello"}],"role":"model"}}]}""",
                    """{"candidates":[{"content":{"parts":[{"text":" there"}],"role":"model"},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":9,"candidatesTokenCount":2}}""",
                ),
            ),
        )
        val messages = sampleMessages + PromptMessage(Role.Assistant, "I am")
        val events = client.collect(
            conn(ApiProvider.Gemini, server.base(), model = "gemini-2.5-flash", useSystemPrompt = true),
            chatRequest(messages = messages, sampler = SamplerSettings(stopStrings = listOf("\nUser:", "this one is far too long"), seed = 3)),
        )
        assertEquals("Hello there", events.text())
        assertEquals("Thinking...", events.reasoning())
        assertEquals(StreamEvent.Done("STOP"), events.last())

        val recorded = server.takeRequest()
        assertEquals("/v1beta/models/gemini-2.5-flash:streamGenerateContent?alt=sse", recorded.path)
        assertEquals(TEST_KEY, recorded.getHeader("x-goog-api-key"))
        assertFalse(recorded.path!!.contains(TEST_KEY))
        val body = recorded.json()
        assertEquals(
            Json.parseToJsonElement(
                """[{"role":"user","parts":[{"text":"Who are you?"}]},{"role":"model","parts":[{"text":"I am"}]}]""",
            ),
            body["contents"],
        )
        assertEquals(
            Json.parseToJsonElement(
                """{"parts":[{"text":"You are Seraphina."},{"text":"User: Hi there"},{"text":"Seraphina: Hello, traveler"}]}""",
            ),
            body["systemInstruction"],
        )
        assertEquals(
            Json.parseToJsonElement(
                """{"stopSequences":["\nUser:"],"candidateCount":1,"maxOutputTokens":300,"temperature":1,"topP":1,
                    "seed":3,"thinkingConfig":{"includeThoughts":true,"thinkingBudget":-1}}""",
            ),
            body["generationConfig"],
        )
        assertEquals(5, body["safetySettings"].toString().split("threshold").size - 1)
    }

    @Test fun `without system prompt everything is user or model and merged`() {
        server.enqueue(jsonResponse("""{"candidates":[{"content":{"parts":[{"text":"Hi!"}]},"finishReason":"STOP"}]}"""))
        val events = client.collect(conn(ApiProvider.Gemini, server.base(), model = "gemini-2.0-flash"), chatRequest(streaming = false))
        assertEquals(listOf(StreamEvent.Text("Hi!"), StreamEvent.Done("STOP")), events)
        val recorded = server.takeRequest()
        assertEquals("/v1beta/models/gemini-2.0-flash:generateContent", recorded.path)
        val body = recorded.json()
        assertEquals(
            Json.parseToJsonElement(
                """[{"role":"user","parts":[{"text":"You are Seraphina.\n\nUser: Hi there\n\nSeraphina: Hello, traveler\n\nWho are you?"}]}]""",
            ),
            body["contents"],
        )
        assertFalse("systemInstruction" in body)
        assertFalse("thinkingConfig" in body["generationConfig"].toString())
    }

    @Test fun `blocked prompt gives a readable error`() {
        server.enqueue(jsonResponse("""{"promptFeedback":{"blockReason":"PROHIBITED_CONTENT"}}"""))
        val e = assertFailsWith<LlmException> {
            client.collect(conn(ApiProvider.Gemini, server.base(), model = "gemini-2.0-flash"), chatRequest(streaming = false))
        }
        assertEquals("Google AI Studio API returned no candidate\nPrompt was blocked due to : PROHIBITED_CONTENT", e.message)
    }

    @Test fun `lists generateContent models across pages`() {
        server.enqueue(
            jsonResponse(
                """{"models":[{"name":"models/gemini-2.5-pro","displayName":"Gemini 2.5 Pro","inputTokenLimit":1048576,
                    "supportedGenerationMethods":["generateContent","countTokens"]},
                   {"name":"models/embedding-001","supportedGenerationMethods":["embedContent"]}],"nextPageToken":"p2"}""",
            ),
        )
        server.enqueue(jsonResponse("""{"models":[{"name":"models/gemma-3-27b-it","supportedGenerationMethods":["generateContent"]}]}"""))
        val models = runBlocking { client.listModels(conn(ApiProvider.Gemini, server.base())) }
        assertEquals(listOf(ModelInfo("gemini-2.5-pro", "Gemini 2.5 Pro", 1048576), ModelInfo("gemma-3-27b-it")), models)
        assertEquals("/v1beta/models?pageSize=1000", server.takeRequest().path)
        assertEquals("/v1beta/models?pageSize=1000&pageToken=p2", server.takeRequest().path)
    }
}
