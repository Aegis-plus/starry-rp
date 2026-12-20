package com.aegisplus.starry.core.llm.internal

import com.aegisplus.starry.core.llm.GenerationRequest
import com.aegisplus.starry.core.llm.LlmConnection
import com.aegisplus.starry.core.llm.LlmException
import com.aegisplus.starry.core.llm.ModelInfo
import com.aegisplus.starry.core.llm.StreamEvent
import com.aegisplus.starry.core.model.PromptMessage
import com.aegisplus.starry.core.model.Role
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.net.URLEncoder

/** ST `gemini.apiVersion` default. */
internal const val GEMINI_API_VERSION = "v1beta"

/**
 * Google AI Studio (Gemini), ported from ST `sendMakerSuiteRequest` + `convertGooglePrompt`.
 * The key goes in the `x-goog-api-key` header instead of ST's `?key=` query, so it never
 * appears in URLs or logs.
 */
internal object GeminiAdapter : ProviderAdapter {

    private val THINKING_CONFIG_MODEL_25 = Regex("^gemini-2.5-(flash|pro)")
    private val IMAGE_SUFFIX = Regex("-image(-preview)?$")
    private val GEMINI_3 = Regex("""^gemini-3[.\d]*-(flash|pro)""")
    private val NO_SAMPLING = Regex("""gemini-3\.[67]-flash|gemini-3\.5-flash-lite""")

    override fun prepare(connection: LlmConnection, request: GenerationRequest): PreparedGeneration {
        val key = connection.key ?: throw LlmException("Google AI Studio API key is missing.")
        val chat = when (request) {
            is GenerationRequest.Chat -> request
            is GenerationRequest.Text -> GenerationRequest.Chat(
                listOf(PromptMessage(Role.User, request.prompt)),
                request.sampler.copy(stopStrings = (request.stop + request.sampler.stopStrings).distinct()),
            )
        }
        val model = connection.model.trim().removePrefix("models/")
        if (model.isEmpty()) throw LlmException("No model selected.")
        val s = chat.sampler
        val names = PromptNames(charName = chat.charName, userName = chat.userName)
        val useSystemPrompt = connection.useSystemPrompt && !model.contains("gemma-3")
        val prompt = convertGooglePrompt(chat.messages.map { it.toWire() }, model, useSystemPrompt, names)

        // ST: getCustomStoppingStrings(5).slice(0, 5).filter(x => x.length >= 1 && x.length <= 16)
        val stops = customStops(s.stopStrings, 5).filter { it.length in 1..16 }
        val noSampling = NO_SAMPLING.containsMatchIn(model)
        val thinkingConfig = (THINKING_CONFIG_MODEL_25.containsMatchIn(model) && !IMAGE_SUFFIX.containsMatchIn(model)) ||
            GEMINI_3.containsMatchIn(model)

        val body = buildJsonObject {
            putJsonArray("contents") {
                prompt.contents.forEach { c ->
                    addJsonObject {
                        put("role", c.role)
                        putJsonArray("parts") { c.parts.forEach { text -> addJsonObject { put("text", text) } } }
                    }
                }
            }
            put("safetySettings", GEMINI_SAFETY)
            putJsonObject("generationConfig") {
                if (stops.isNotEmpty()) putJsonArray("stopSequences") { stops.forEach { add(it) } }
                if (!noSampling) put("candidateCount", 1)
                put("maxOutputTokens", s.maxTokens)
                if (!noSampling) {
                    putNumber("temperature", s.temperature)
                    putNumber("topP", s.topP)
                    if (s.topK > 0) put("topK", s.topK)
                }
                s.seed?.takeIf { it >= 0 }?.let { put("seed", it) }
                if (thinkingConfig) {
                    putJsonObject("thinkingConfig") {
                        put("includeThoughts", connection.includeReasoning)
                        // Reasoning effort "auto": Gemini 2.5 gets a dynamic budget (-1), Gemini 3 none.
                        if (!GEMINI_3.containsMatchIn(model)) put("thinkingBudget", -1)
                    }
                }
            }
            if (useSystemPrompt && prompt.systemInstruction.isNotEmpty()) {
                putJsonObject("systemInstruction") {
                    putJsonArray("parts") { prompt.systemInstruction.forEach { text -> addJsonObject { put("text", text) } } }
                }
            }
        }

        val method = if (s.streaming) "streamGenerateContent?alt=sse" else "generateContent"
        val url = "${connection.base}/$GEMINI_API_VERSION/models/${URLEncoder.encode(model, "UTF-8")}:$method"
        return PreparedGeneration(
            call = HttpCall(url, mapOf("Content-Type" to "application/json", "x-goog-api-key" to key), body, key),
            streaming = s.streaming,
            newDecoder = { GeminiStreamDecoder(connection.includeReasoning, key) },
            parseResponse = { json -> parseGeminiResponse(json, connection.includeReasoning, key) },
        )
    }

    override fun modelsCall(connection: LlmConnection): HttpCall {
        val key = connection.key ?: throw LlmException("Google AI Studio API key is missing.")
        return HttpCall("${connection.base}/$GEMINI_API_VERSION/models?pageSize=1000", mapOf("x-goog-api-key" to key), secret = key)
    }

    override fun nextModelsPage(connection: LlmConnection, json: JsonElement): HttpCall? {
        val token = json["nextPageToken"].str?.takeIf { it.isNotEmpty() } ?: return null
        val key = connection.key ?: return null
        val url = "${connection.base}/$GEMINI_API_VERSION/models?pageSize=1000&pageToken=${URLEncoder.encode(token, "UTF-8")}"
        return HttpCall(url, mapOf("x-goog-api-key" to key), secret = key)
    }

    override fun parseModels(json: JsonElement): List<ModelInfo> =
        json["models"].arr.orEmpty()
            .filter { m -> m["supportedGenerationMethods"].arr.orEmpty().any { it.str == "generateContent" } }
            .mapNotNull { m ->
                val name = m["name"].str ?: return@mapNotNull null
                ModelInfo(name.removePrefix("models/"), m["displayName"].str, m["inputTokenLimit"].int)
            }
}

private fun geminiParts(json: JsonElement?) = json["candidates"][0]["content"]["parts"].arr.orEmpty()

internal class GeminiStreamDecoder(private val includeReasoning: Boolean, private val secret: String?) : StreamDecoder {
    // Gemini closes the stream after the last chunk; there is no terminator event.
    override val finished = false
    override var finishReason: String? = null
        private set

    override fun decode(event: SseEvent): List<StreamEvent> {
        val json = parseJsonOrNull(event.data) ?: return emptyList()
        throwIfStreamError(json, secret)
        val out = mutableListOf<StreamEvent>()
        val parts = geminiParts(json)
        if (includeReasoning) {
            val thought = parts.filter { it["thought"].bool == true }.mapNotNull { it["text"].str }.joinToString("")
            if (thought.isNotEmpty()) out += StreamEvent.Reasoning(thought)
        }
        val text = parts.filter { it["thought"].bool != true }.mapNotNull { it["text"].str }.joinToString("")
        if (text.isNotEmpty()) out += StreamEvent.Text(text)
        json["candidates"][0]["finishReason"].str?.let { finishReason = it }
        json["usageMetadata"].obj?.let { u ->
            out += StreamEvent.Usage(u["promptTokenCount"].int, u["candidatesTokenCount"].int)
        }
        return out
    }
}

internal fun parseGeminiResponse(json: JsonElement, includeReasoning: Boolean, secret: String?): ParsedReply {
    throwIfStreamError(json, secret)
    val candidates = json["candidates"].arr
    if (candidates.isNullOrEmpty()) {
        var message = "Google AI Studio API returned no candidate"
        json["promptFeedback"]["blockReason"].str?.let { message += "\nPrompt was blocked due to : $it" }
        throw LlmException(message)
    }
    val parts = geminiParts(json)
    val out = mutableListOf<StreamEvent>()
    if (includeReasoning) {
        val thought = parts.filter { it["thought"].bool == true }.mapNotNull { it["text"].str }.joinToString("\n\n")
        if (thought.isNotEmpty()) out += StreamEvent.Reasoning(thought)
    }
    val text = parts.filter { it["thought"].bool != true }.mapNotNull { it["text"].str }.joinToString("\n\n")
    if (text.isEmpty()) throw LlmException("Google AI Studio Candidate text empty")
    out += StreamEvent.Text(text)
    json["usageMetadata"].obj?.let { u -> out += StreamEvent.Usage(u["promptTokenCount"].int, u["candidatesTokenCount"].int) }
    return ParsedReply(out, candidates[0]["finishReason"].str)
}
