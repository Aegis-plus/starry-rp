package com.aegisplus.starry.core.llm

import com.aegisplus.starry.core.model.ApiProvider
import com.aegisplus.starry.core.model.PromptMessage
import com.aegisplus.starry.core.model.Role
import com.aegisplus.starry.core.model.SamplerSettings
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest

const val TEST_KEY = "sk-test-SECRET-1234567890"

fun MockWebServer.base(suffix: String = ""): String = url("/").toString().trimEnd('/') + suffix

fun conn(
    provider: ApiProvider,
    baseUrl: String,
    model: String = "test-model",
    key: String? = TEST_KEY,
    useSystemPrompt: Boolean = false,
    includeReasoning: Boolean = true,
) = LlmConnection(provider, baseUrl, key, model, useSystemPrompt, includeReasoning)

val sampleMessages = listOf(
    PromptMessage(Role.System, "You are Seraphina."),
    PromptMessage(Role.System, "Hi there", name = "example_user"),
    PromptMessage(Role.System, "Hello, traveler", name = "example_assistant"),
    PromptMessage(Role.User, "Who are you?"),
)

fun chatRequest(
    streaming: Boolean = true,
    messages: List<PromptMessage> = sampleMessages,
    sampler: SamplerSettings = SamplerSettings(streaming = streaming),
    prefill: String = "",
) = GenerationRequest.Chat(messages, sampler, assistantPrefill = prefill, userName = "User", charName = "Seraphina")

fun sse(vararg events: String): String = events.joinToString("") { "data: $it\n\n" }

fun MockResponse.sseBody(body: String, chunk: Int = 7): MockResponse =
    setHeader("Content-Type", "text/event-stream").setChunkedBody(body, chunk)

fun jsonResponse(body: String, code: Int = 200): MockResponse =
    MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

fun RecordedRequest.json(): JsonObject = Json.parseToJsonElement(body.readUtf8()).jsonObject

fun LlmClient.collect(connection: LlmConnection, request: GenerationRequest): List<StreamEvent> =
    runBlocking { stream(connection, request).toList() }

fun List<StreamEvent>.text() = filterIsInstance<StreamEvent.Text>().joinToString("") { it.delta }
fun List<StreamEvent>.reasoning() = filterIsInstance<StreamEvent.Reasoning>().joinToString("") { it.delta }
