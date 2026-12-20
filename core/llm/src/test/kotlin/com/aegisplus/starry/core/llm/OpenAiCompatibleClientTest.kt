package com.aegisplus.starry.core.llm

import com.aegisplus.starry.core.model.ApiProvider
import com.aegisplus.starry.core.model.SamplerSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpenAiCompatibleClientTest {
    private lateinit var server: MockWebServer
    private val client = DefaultLlmClient()

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() {
        server.shutdown()
    }

    @Test fun `openrouter request has ST shape and headers`() {
        server.enqueue(MockResponse().sseBody(sse("""{"choices":[{"delta":{"content":"Hi"}}]}""", "[DONE]")))
        client.collect(conn(ApiProvider.OpenRouter, server.base("/api/v1")), chatRequest())

        val recorded = server.takeRequest()
        assertEquals("/api/v1/chat/completions", recorded.path)
        assertEquals("Bearer $TEST_KEY", recorded.getHeader("Authorization"))
        assertEquals("https://github.com/Aegis-plus/starry-rp", recorded.getHeader("HTTP-Referer"))
        assertEquals("Starry", recorded.getHeader("X-Title"))
        val expected = Json.parseToJsonElement(
            """
            {"messages":[
              {"role":"system","content":"You are Seraphina."},
              {"role":"system","content":"Hi there","name":"example_user"},
              {"role":"system","content":"Hello, traveler","name":"example_assistant"},
              {"role":"user","content":"Who are you?"}],
             "model":"test-model","temperature":1,"max_tokens":300,"stream":true,
             "presence_penalty":0,"frequency_penalty":0,"top_p":1,"top_k":0,
             "reasoning":{"exclude":false},"min_p":0,"repetition_penalty":1}
            """,
        )
        assertEquals(expected, recorded.json())
    }

    @Test fun `openai sends seed and capped stop strings, reasoning models use max_completion_tokens`() {
        server.enqueue(MockResponse().sseBody(sse("[DONE]")))
        val sampler = SamplerSettings(seed = 42, stopStrings = listOf("a", "", "b", "c", "d", "e"), temperature = 0.7)
        client.collect(conn(ApiProvider.OpenAI, server.base("/v1"), model = "gpt-4o"), chatRequest(sampler = sampler))
        val body = server.takeRequest().json()
        assertEquals("""["a","b","c","d"]""", body["stop"].toString())
        assertEquals("42", body["seed"].toString())
        assertEquals("0.7", body["temperature"].toString())

        server.enqueue(MockResponse().sseBody(sse("[DONE]")))
        client.collect(conn(ApiProvider.OpenAI, server.base("/v1"), model = "o3-mini"), chatRequest(sampler = sampler))
        val o3 = server.takeRequest().json()
        assertEquals("300", o3["max_completion_tokens"].toString())
        assertFalse("max_tokens" in o3 || "temperature" in o3 || "stop" in o3 || "top_p" in o3)
    }

    @Test fun `streams text across split chunks with multibyte characters`() {
        val body = sse(
            """{"choices":[{"delta":{"role":"assistant","content":""}}]}""",
            """{"choices":[{"delta":{"content":"Héllo "}}]}""",
            """{"choices":[{"delta":{"content":"wörld 🌟"},"finish_reason":"stop"}],"usage":{"prompt_tokens":12,"completion_tokens":3}}""",
            "[DONE]",
        )
        server.enqueue(MockResponse().sseBody(body, chunk = 3))
        val events = client.collect(conn(ApiProvider.CustomOpenAI, server.base("/v1"), key = null), chatRequest())
        assertEquals("Héllo wörld 🌟", events.text())
        assertEquals(StreamEvent.Usage(12, 3), events.filterIsInstance<StreamEvent.Usage>().single())
        assertEquals(StreamEvent.Done("stop"), events.last())
        assertEquals(null, server.takeRequest().getHeader("Authorization"))
    }

    @Test fun `deepseek merges strictly, marks prefix and streams reasoning_content`() {
        val body = sse(
            """{"choices":[{"delta":{"reasoning_content":"Let me "}}]}""",
            """{"choices":[{"delta":{"reasoning_content":"think."}}]}""",
            """{"choices":[{"delta":{"content":"Answer"}}]}""",
            "[DONE]",
        )
        server.enqueue(MockResponse().sseBody(body))
        val messages = sampleMessages + com.aegisplus.starry.core.model.PromptMessage(
            com.aegisplus.starry.core.model.Role.Assistant, "I am",
        )
        val events = client.collect(conn(ApiProvider.DeepSeek, server.base()), chatRequest(messages = messages))
        assertEquals("Let me think.", events.reasoning())
        assertEquals("Answer", events.text())

        val recorded = server.takeRequest()
        assertEquals("/chat/completions", recorded.path)
        val expected = Json.parseToJsonElement(
            """
            {"messages":[
              {"role":"system","content":"You are Seraphina.\n\nUser: Hi there\n\nSeraphina: Hello, traveler"},
              {"role":"user","content":"Who are you?"},
              {"role":"assistant","content":"I am","prefix":true}],
             "model":"test-model","temperature":1,"max_tokens":300,"stream":true,
             "presence_penalty":0,"frequency_penalty":0,"top_p":1,"thinking":{"type":"enabled"}}
            """,
        )
        assertEquals(expected, recorded.json())
    }

    @Test fun `reasoning is dropped when not requested`() {
        server.enqueue(MockResponse().sseBody(sse("""{"choices":[{"delta":{"reasoning":"hidden","content":"shown"}}]}""", "[DONE]")))
        val events = client.collect(conn(ApiProvider.OpenRouter, server.base(), includeReasoning = false), chatRequest())
        assertEquals("", events.reasoning())
        assertEquals("shown", events.text())
        assertEquals("""{"exclude":true}""", server.takeRequest().json()["reasoning"].toString())
    }

    @Test fun `mistral converts names and uses random_seed`() {
        server.enqueue(MockResponse().sseBody(sse("""{"choices":[{"delta":{"content":[{"type":"text","text":"Bonjour"}]}}]}""", "[DONE]")))
        val events = client.collect(
            conn(ApiProvider.Mistral, server.base("/v1")),
            chatRequest(sampler = SamplerSettings(seed = 7)),
        )
        assertEquals("Bonjour", events.text())
        val body = server.takeRequest().json()
        assertEquals("7", body["random_seed"].toString())
        assertEquals("false", body["safe_prompt"].toString())
        assertEquals(
            """[{"role":"system","content":"You are Seraphina."},{"role":"system","content":"User: Hi there"},""" +
                """{"role":"system","content":"Seraphina: Hello, traveler"},{"role":"user","content":"Who are you?"}]""",
            body["messages"].toString(),
        )
    }

    @Test fun `non streaming returns text reasoning usage and done`() {
        server.enqueue(
            jsonResponse(
                """{"choices":[{"message":{"content":"Hello!","reasoning_content":"hmm"},"finish_reason":"length"}],
                   "usage":{"prompt_tokens":5,"completion_tokens":2}}""",
            ),
        )
        val events = client.collect(conn(ApiProvider.XAi, server.base("/v1")), chatRequest(streaming = false))
        assertEquals(
            listOf(
                StreamEvent.Reasoning("hmm"),
                StreamEvent.Text("Hello!"),
                StreamEvent.Usage(5, 2),
                StreamEvent.Done("length"),
            ),
            events,
        )
        assertEquals("false", server.takeRequest().json()["stream"].toString())
    }

    @Test fun `http error includes API message and never the key`() {
        server.enqueue(jsonResponse("""{"error":{"message":"Incorrect API key provided: $TEST_KEY","type":"invalid_request_error"}}""", 401))
        val e = assertFailsWith<LlmException> { client.collect(conn(ApiProvider.OpenAI, server.base("/v1")), chatRequest()) }
        assertEquals(401, e.httpStatus)
        assertTrue(e.message!!.startsWith("HTTP 401: Incorrect API key provided"), e.message)
        assertFalse(e.message!!.contains(TEST_KEY))
    }

    @Test fun `plain text error body is passed through`() {
        server.enqueue(MockResponse().setResponseCode(502).setBody("Bad gateway from upstream"))
        val e = assertFailsWith<LlmException> { client.collect(conn(ApiProvider.Groq, server.base()), chatRequest(streaming = false)) }
        assertEquals("HTTP 502: Bad gateway from upstream", e.message)
    }

    @Test fun `error object inside the stream is thrown`() {
        server.enqueue(MockResponse().sseBody(sse("""{"choices":[{"delta":{"content":"Hi"}}]}""", """{"error":{"message":"Provider overloaded","code":502}}""")))
        val e = assertFailsWith<LlmException> { client.collect(conn(ApiProvider.OpenRouter, server.base()), chatRequest()) }
        assertEquals("Provider overloaded", e.message)
    }

    @Test fun `missing key fails before any request`() {
        val e = assertFailsWith<LlmException> { client.collect(conn(ApiProvider.OpenAI, server.base(), key = " "), chatRequest()) }
        assertTrue(e.message!!.contains("API key is missing"))
        assertEquals(0, server.requestCount)
    }

    @Test fun `cancelling the collector cancels the HTTP call`() {
        val canceled = CountDownLatch(1)
        val okHttp = OkHttpClient.Builder().eventListener(object : EventListener() {
            override fun canceled(call: Call) = canceled.countDown()
        }).build()
        val slowClient = DefaultLlmClient(okHttp)
        HangingSseServer(sse("""{"choices":[{"delta":{"content":"first"}}]}""")).use { hanging ->
            val event = runBlocking {
                withTimeout(5_000) { slowClient.stream(conn(ApiProvider.OpenAI, hanging.base), chatRequest()).first() }
            }
            assertEquals(StreamEvent.Text("first"), event)
            assertTrue(canceled.await(5, TimeUnit.SECONDS), "HTTP call was not cancelled")
            assertEquals(true, hanging.clientHungUp.poll(5, TimeUnit.SECONDS), "connection still open")
        }
    }

    @Test fun `lists and sorts models`() {
        server.enqueue(jsonResponse("""{"data":[{"id":"z-model","context_length":8192,"name":"Z"},{"id":"a-model"}]}"""))
        val models = runBlocking { client.listModels(conn(ApiProvider.OpenRouter, server.base("/api/v1"))) }
        assertEquals(listOf(ModelInfo("a-model"), ModelInfo("z-model", "Z", 8192)), models)
        val recorded = server.takeRequest()
        assertEquals("/api/v1/models", recorded.path)
        assertEquals("GET", recorded.method)
    }

    @Test fun `test connection reports success and failure`() {
        server.enqueue(jsonResponse("""{"data":[{"id":"a"},{"id":"b"}]}"""))
        assertEquals(ConnectionTestResult.Success(2), runBlocking { client.testConnection(conn(ApiProvider.Groq, server.base())) })
        server.enqueue(jsonResponse("""{"error":{"message":"Invalid API Key"}}""", 401))
        assertEquals(
            ConnectionTestResult.Failure("HTTP 401: Invalid API Key"),
            runBlocking { client.testConnection(conn(ApiProvider.Groq, server.base())) },
        )
    }

    @Test fun `public cleartext url is refused`() {
        val e = assertFailsWith<LlmException> {
            client.collect(conn(ApiProvider.CustomOpenAI, "http://example.com/v1"), chatRequest())
        }
        assertTrue(e.message!!.contains("Plain HTTP"), e.message)
    }
}
