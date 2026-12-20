package com.aegisplus.starry.core.llm

import com.aegisplus.starry.core.model.ApiProvider
import com.aegisplus.starry.core.model.SamplerSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TextGenClientTest {
    private lateinit var server: MockWebServer
    private val client = DefaultLlmClient()

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() {
        server.shutdown()
    }

    private val sampler = SamplerSettings(
        temperature = 0.8, topP = 0.9, topK = 40, minP = 0.05, repetitionPenalty = 1.1,
        maxTokens = 200, contextSize = 4096, seed = 5, stopStrings = listOf("\n###"),
    )
    private fun textRequest(streaming: Boolean = true) =
        GenerationRequest.Text("<|im_start|>user\nHi<|im_end|>\n<|im_start|>assistant\n", listOf("<|im_end|>", "\n###"), sampler.copy(streaming = streaming))

    @Test fun `koboldcpp uses v1 completions with ST sampler names`() {
        server.enqueue(
            MockResponse().sseBody(
                sse(
                    """{"id":"cmpl-1","object":"text_completion","choices":[{"index":0,"text":"Hel","finish_reason":null}]}""",
                    """{"id":"cmpl-1","object":"text_completion","choices":[{"index":0,"text":"lo","finish_reason":"stop"}]}""",
                    "[DONE]",
                ),
                chunk = 5,
            ),
        )
        val events = client.collect(conn(ApiProvider.KoboldCpp, server.base("/v1/"), model = "", key = null), textRequest())
        assertEquals("Hello", events.text())
        assertEquals(StreamEvent.Done("stop"), events.last())

        val recorded = server.takeRequest()
        assertEquals("/v1/completions", recorded.path)
        val body = recorded.json()
        assertFalse("model" in body)
        assertEquals("200", body["max_new_tokens"].toString())
        assertEquals("200", body["max_tokens"].toString())
        assertEquals("0.8", body["temperature"].toString())
        assertEquals("1.1", body["rep_pen"].toString())
        assertEquals("1.1", body["repetition_penalty"].toString())
        assertEquals("0.05", body["min_p"].toString())
        assertEquals("40", body["top_k"].toString())
        assertEquals("4096", body["truncation_length"].toString())
        assertEquals("5", body["seed"].toString())
        assertEquals("5", body["sampler_seed"].toString())
        assertEquals("""["<|im_end|>","\n###"]""", body["stop"].toString())
        assertEquals(body["stop"], body["stopping_strings"])
        assertEquals("true", body["trim_stop"].toString())
        assertEquals("[6,0,1,3,4,2,5]", body["sampler_order"].toString())
        assertEquals("true", body["stream"].toString())
    }

    @Test fun `llama cpp completion endpoint streams content until stop`() {
        server.enqueue(
            MockResponse().sseBody(
                sse(
                    """{"content":"Hi","stop":false}""",
                    """{"content":" you","stop":false}""",
                    """{"content":"","stop":true,"stop_type":"eos","timings":{}}""",
                ),
            ),
        )
        val events = client.collect(conn(ApiProvider.LlamaCpp, server.base(), key = null), textRequest())
        assertEquals("Hi you", events.text())
        assertEquals(StreamEvent.Done("eos"), events.last())
        val recorded = server.takeRequest()
        assertEquals("/completion", recorded.path)
        val body = recorded.json()
        assertEquals("true", body["cache_prompt"].toString())
        assertEquals("200", body["n_predict"].toString())
        assertEquals("1.1", body["repeat_penalty"].toString())
        assertEquals("test-model", body["model"]?.toString()?.trim('"'))
    }

    @Test fun `ollama sends options and parses ndjson`() {
        val ndjson = listOf(
            """{"model":"llama3","response":"Hel","done":false}""",
            """{"model":"llama3","response":"lo","thinking":"","done":false}""",
            """{"model":"llama3","response":"","done":true,"done_reason":"stop","prompt_eval_count":20,"eval_count":2}""",
        ).joinToString("\n") + "\n"
        server.enqueue(MockResponse().setHeader("Content-Type", "application/x-ndjson").setChunkedBody(ndjson, 9))
        val events = client.collect(conn(ApiProvider.Ollama, server.base(), model = "llama3", key = null), textRequest())
        assertEquals("Hello", events.text())
        assertEquals(StreamEvent.Usage(20, 2), events.filterIsInstance<StreamEvent.Usage>().single())
        assertEquals(StreamEvent.Done("stop"), events.last())

        val recorded = server.takeRequest()
        assertEquals("/api/generate", recorded.path)
        val body = recorded.json()
        assertEquals("\"llama3\"", body["model"].toString())
        assertEquals("true", body["raw"].toString())
        assertEquals("-1", body["keep_alive"].toString())
        val options = body["options"].toString()
        assertTrue(options.contains("\"num_predict\":200") && options.contains("\"num_ctx\":4096") && options.contains("\"repeat_penalty\":1.1"), options)
        assertFalse(options.contains("max_new_tokens"))
    }

    @Test fun `ooba and tabby non streaming`() {
        server.enqueue(jsonResponse("""{"choices":[{"text":"Done.","finish_reason":"length"}],"usage":{"prompt_tokens":10,"completion_tokens":2}}"""))
        val events = client.collect(conn(ApiProvider.Tabby, server.base("/v1"), key = "tabby-key"), textRequest(streaming = false))
        assertEquals(listOf(StreamEvent.Text("Done."), StreamEvent.Usage(10, 2), StreamEvent.Done("length")), events)
        val recorded = server.takeRequest()
        assertEquals("/v1/completions", recorded.path)
        assertEquals("tabby-key", recorded.getHeader("x-api-key"))
        assertEquals("Bearer tabby-key", recorded.getHeader("Authorization"))
        assertEquals("true", recorded.json()["temperature_last"].toString())
    }

    @Test fun `model listing endpoints per backend`() {
        server.enqueue(jsonResponse("""{"object":"list","data":[{"id":"koboldcpp/Mythomax"}]}"""))
        assertEquals(listOf("koboldcpp/Mythomax"), runBlocking { client.listModels(conn(ApiProvider.KoboldCpp, server.base(), key = null)) }.map { it.id })
        assertEquals("/v1/models", server.takeRequest().path)

        server.enqueue(jsonResponse("""{"object":"list","data":[{"id":"exl2-model"}]}"""))
        runBlocking { client.listModels(conn(ApiProvider.Tabby, server.base("/v1"), key = null)) }
        assertEquals("/v1/model/list", server.takeRequest().path)

        server.enqueue(jsonResponse("""{"models":[{"name":"llama3:8b"},{"name":"mistral:latest"}]}"""))
        assertEquals(
            ConnectionTestResult.Success(2),
            runBlocking { client.testConnection(conn(ApiProvider.Ollama, server.base(), key = null)) },
        )
        assertEquals("/api/tags", server.takeRequest().path)
    }

    @Test fun `connection refused is a readable failure`() {
        val port = server.port
        server.shutdown()
        val result = runBlocking { client.testConnection(conn(ApiProvider.KoboldCpp, "http://127.0.0.1:$port", key = null)) }
        assertTrue(result is ConnectionTestResult.Failure && result.message.contains("127.0.0.1"), result.toString())
    }

    @Test fun `cancelling a koboldcpp stream sends abort`() {
        HangingSseServer(sse("""{"choices":[{"index":0,"text":"first"}]}""")).use { hanging ->
            val event = runBlocking {
                withTimeout(5_000) { client.stream(conn(ApiProvider.KoboldCpp, hanging.base, key = null), textRequest()).first() }
            }
            assertEquals(StreamEvent.Text("first"), event)
            assertEquals("POST /v1/completions", hanging.nextRequest())
            assertEquals("POST /api/extra/abort", hanging.nextRequest())
        }
    }

    @Test fun `finished stream does not send abort`() {
        server.enqueue(MockResponse().sseBody(sse("""{"choices":[{"index":0,"text":"ok","finish_reason":"stop"}]}""", "[DONE]")))
        client.collect(conn(ApiProvider.KoboldCpp, server.base(), key = null), textRequest())
        server.takeRequest()
        assertEquals(null, server.takeRequest(500, TimeUnit.MILLISECONDS))
    }
}
