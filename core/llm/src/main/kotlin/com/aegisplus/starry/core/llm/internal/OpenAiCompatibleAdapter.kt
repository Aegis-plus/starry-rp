package com.aegisplus.starry.core.llm.internal

import com.aegisplus.starry.core.llm.GenerationRequest
import com.aegisplus.starry.core.llm.LlmConnection
import com.aegisplus.starry.core.llm.LlmException
import com.aegisplus.starry.core.llm.ModelInfo
import com.aegisplus.starry.core.llm.StreamEvent
import com.aegisplus.starry.core.model.ApiProvider
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Headers SillyTavern sends to OpenRouter (`OPENROUTER_HEADERS`), with Starry's identity. */
internal val OPENROUTER_HEADERS = mapOf(
    "HTTP-Referer" to "https://github.com/Aegis-plus/starry-rp",
    "X-Title" to "Starry",
)

/** ST `GEMINI_SAFETY`: all categories off (also sent to Gemini models via OpenRouter). */
internal val GEMINI_SAFETY: JsonArray = buildJsonArray {
    listOf(
        "HARM_CATEGORY_HARASSMENT",
        "HARM_CATEGORY_HATE_SPEECH",
        "HARM_CATEGORY_SEXUALLY_EXPLICIT",
        "HARM_CATEGORY_DANGEROUS_CONTENT",
        "HARM_CATEGORY_CIVIC_INTEGRITY",
    ).forEach { category ->
        add(buildJsonObject { put("category", category); put("threshold", "OFF") })
    }
}

/**
 * OpenAI-compatible Chat Completion APIs: OpenAI, OpenRouter, DeepSeek, Groq, xAI, Mistral, custom.
 * Request shape = ST `createGenerationParameters` (client) + `/generate` (server) per source.
 */
internal object OpenAiCompatibleAdapter : ProviderAdapter {

    private val SEED_SOURCES = setOf(
        ApiProvider.OpenAI, ApiProvider.OpenRouter, ApiProvider.Mistral, ApiProvider.CustomOpenAI,
        ApiProvider.Groq, ApiProvider.XAi,
    )

    /** ST `openai_max_stop_strings`, used for sources without their own limit. */
    private const val MAX_STOP_STRINGS = 4

    override fun prepare(connection: LlmConnection, request: GenerationRequest): PreparedGeneration {
        val provider = connection.provider
        if (provider.needsApiKey && connection.key == null) {
            throw LlmException("${provider.name} API key is missing.")
        }
        val chat = when (request) {
            is GenerationRequest.Chat -> request
            is GenerationRequest.Text -> GenerationRequest.Chat(
                messages = listOf(com.aegisplus.starry.core.model.PromptMessage(com.aegisplus.starry.core.model.Role.User, request.prompt)),
                sampler = request.sampler.copy(stopStrings = (request.stop + request.sampler.stopStrings).distinct()),
            )
        }
        val model = connection.model.trim()
        if (model.isEmpty()) throw LlmException("No model selected.")
        val s = chat.sampler
        val names = PromptNames(charName = chat.charName, userName = chat.userName)
        val stream = s.streaming

        val messages: List<WireMessage> = chat.messages.map { it.toWire() }.let { wire ->
            when (provider) {
                ApiProvider.DeepSeek -> addAssistantPrefix(mergeMessages(wire, names, strict = true))
                ApiProvider.Mistral -> convertMistralMessages(wire, names)
                ApiProvider.XAi -> convertXaiMessages(wire, names)
                else -> wire
            }
        }

        // Client-side parameter set (createGenerationParameters), then per-source edits.
        val p = LinkedHashMap<String, JsonElement?>()
        p["temperature"] = jsNumber(s.temperature)
        p["frequency_penalty"] = jsNumber(s.frequencyPenalty)
        p["presence_penalty"] = jsNumber(s.presencePenalty)
        p["top_p"] = jsNumber(s.topP)
        p["max_tokens"] = JsonPrimitive(s.maxTokens)
        val stopLimit = if (provider == ApiProvider.Mistral) null else MAX_STOP_STRINGS
        customStops(s.stopStrings, stopLimit).takeIf { it.isNotEmpty() }?.let { stops ->
            p["stop"] = JsonArray(stops.map(::JsonPrimitive))
        }
        when (provider) {
            ApiProvider.OpenRouter -> {
                p["top_k"] = JsonPrimitive(s.topK)
                p["min_p"] = jsNumber(s.minP)
                p["repetition_penalty"] = jsNumber(s.repetitionPenalty)
            }
            ApiProvider.DeepSeek -> if (s.topP == 0.0) p["top_p"] = JsonPrimitive(Math.ulp(1.0))
            ApiProvider.XAi -> applyXaiRules(model, p)
            else -> Unit
        }
        if (provider in SEED_SOURCES && (s.seed ?: -1) >= 0) p["seed"] = JsonPrimitive(s.seed)
        applyModelRules(provider, model, p)

        val base = generateBase(connection)
        val headers = buildMap {
            put("Content-Type", "application/json")
            connection.key?.let { put("Authorization", "Bearer $it") }
            if (provider == ApiProvider.OpenRouter) putAll(OPENROUTER_HEADERS)
        }

        val body = buildJsonObject {
            putJsonArray("messages") { messages.forEach { add(it.toJson()) } }
            put("model", model)
            when (provider) {
                ApiProvider.Mistral -> mistralBody(p, stream, s.seed)
                ApiProvider.DeepSeek -> {
                    putAll(p, "temperature", "max_tokens")
                    put("stream", stream)
                    putAll(p, "presence_penalty", "frequency_penalty", "top_p", "stop", "seed")
                    putJsonObject("thinking") { put("type", if (connection.includeReasoning) "enabled" else "disabled") }
                }
                else -> {
                    putAll(p, "temperature", "max_tokens", "max_completion_tokens")
                    put("stream", stream)
                    putAll(p, "presence_penalty", "frequency_penalty", "top_p", "top_k", "stop", "seed")
                    if (provider == ApiProvider.OpenRouter) {
                        putJsonObject("reasoning") { put("exclude", !connection.includeReasoning) }
                        putAll(p, "min_p", "repetition_penalty")
                        if (Regex("google/gemini").containsMatchIn(model)) put("safety_settings", GEMINI_SAFETY)
                    }
                }
            }
        }

        return PreparedGeneration(
            call = HttpCall("$base/chat/completions", headers, body, connection.key),
            streaming = stream,
            newDecoder = { OpenAiStreamDecoder(connection.includeReasoning, connection.key) },
            parseResponse = { json -> parseOpenAiResponse(json, connection.includeReasoning, connection.key) },
        )
    }

    private fun JsonObjectBuilder.mistralBody(p: Map<String, JsonElement?>, stream: Boolean, seed: Long?) {
        putAll(p, "temperature", "top_p", "frequency_penalty", "presence_penalty", "max_tokens")
        put("stream", stream)
        put("safe_prompt", false)
        if (seed != null && seed >= 0) put("random_seed", seed)
        putAll(p, "stop")
    }

    private fun JsonObjectBuilder.putAll(p: Map<String, JsonElement?>, vararg keys: String) {
        keys.forEach { k -> p[k]?.let { put(k, it) } }
    }

    private fun WireMessage.toJson(): JsonObject = buildJsonObject {
        put("role", role)
        put("content", content)
        name?.let { put("name", it) }
        if (prefix) put("prefix", true)
    }

    /** xAI model quirks from `createGenerationParameters`. */
    private fun applyXaiRules(model: String, p: MutableMap<String, JsonElement?>) {
        if (model.contains("grok-3-mini")) {
            p.remove("presence_penalty"); p.remove("frequency_penalty"); p.remove("stop")
        }
        if (model.contains("grok-4") || model.contains("grok-code")) {
            p.remove("presence_penalty"); p.remove("frequency_penalty")
            if (!model.contains("grok-4-fast-non-reasoning")) p.remove("stop")
        }
    }

    /** OpenAI reasoning models and Claude 5 quirks from `createGenerationParameters`. */
    private fun applyModelRules(provider: ApiProvider, model: String, p: MutableMap<String, JsonElement?>) {
        val gpt = provider == ApiProvider.OpenAI || provider == ApiProvider.OpenRouter
        val oSeries = (provider == ApiProvider.OpenAI && Regex("^(o1|o3|o4)").containsMatchIn(model)) ||
            (provider == ApiProvider.OpenRouter && Regex("^openai/(o1|o3|o4)").containsMatchIn(model))
        if (gpt && Regex("gpt").containsMatchIn(model) && model.contains("vision")) p.remove("stop")
        if (oSeries) {
            p["max_completion_tokens"] = p.remove("max_tokens")
            listOf("stop", "temperature", "top_p", "frequency_penalty", "presence_penalty").forEach(p::remove)
        }
        if (gpt && Regex("gpt-5").containsMatchIn(model)) {
            p["max_completion_tokens"] = p.remove("max_tokens")
            if (Regex("gpt-5-chat-latest").containsMatchIn(model)) {
                // keeps sampling params
            } else if (Regex("""gpt-5\.(1|2|3|4)""").containsMatchIn(model) && !model.contains("chat-latest")) {
                listOf("frequency_penalty", "presence_penalty", "stop").forEach(p::remove)
            } else {
                listOf("temperature", "top_p", "frequency_penalty", "presence_penalty", "stop").forEach(p::remove)
            }
        }
        if (gpt && Regex("gpt-6-astra").containsMatchIn(model)) {
            p["max_completion_tokens"] = p.remove("max_tokens")
            p.remove("temperature"); p.remove("top_p")
        }
        if (Regex("claude-(fable|opus-5|sonnet-5)").containsMatchIn(model)) {
            listOf("temperature", "top_p", "top_k", "frequency_penalty", "presence_penalty").forEach(p::remove)
        }
    }

    /** DeepSeek generation uses the `/beta` endpoint (prefix completion), like ST's `API_DEEPSEEK`. */
    private fun generateBase(connection: LlmConnection): String {
        val base = connection.base
        return if (connection.provider == ApiProvider.DeepSeek && base == ApiProvider.DeepSeek.defaultBaseUrl) "$base/beta" else base
    }

    override fun modelsCall(connection: LlmConnection): HttpCall {
        if (connection.provider.needsApiKey && connection.key == null) {
            throw LlmException("${connection.provider.name} API key is missing.")
        }
        val headers = buildMap {
            connection.key?.let { put("Authorization", "Bearer $it") }
            if (connection.provider == ApiProvider.OpenRouter) putAll(OPENROUTER_HEADERS)
        }
        val base = connection.base.removeSuffix("/beta")
        return HttpCall("$base/models", headers, secret = connection.key)
    }

    override fun parseModels(json: JsonElement): List<ModelInfo> {
        val list = json["data"].arr ?: json.arr ?: return emptyList()
        return list.mapNotNull { m ->
            val id = m["id"].str ?: return@mapNotNull null
            ModelInfo(
                id = id,
                displayName = m["name"].str ?: m["display_name"].str,
                contextLength = m["context_length"].int ?: m["context_window"].int ?: m["max_context_length"].int,
            )
        }.sortedBy { it.id }
    }
}

/** Text of an OpenAI `content` value: a string, or Mistral's array of `{type, text}` chunks. */
private fun contentText(content: JsonElement?): String = when (content) {
    is JsonPrimitive -> content.str.orEmpty()
    is JsonArray -> content.mapNotNull { it["text"].str }.filter { it.isNotEmpty() }.joinToString("")
    else -> ""
}

/** Mistral magistral reasoning: `content[0].thinking[0].text`. */
private fun mistralThinking(content: JsonElement?): String? =
    (content as? JsonArray)?.firstNotNullOfOrNull { it["thinking"][0]["text"].str }

private fun usageEvent(json: JsonElement?): StreamEvent.Usage? {
    val usage = json["usage"].obj ?: return null
    return StreamEvent.Usage(usage["prompt_tokens"].int, usage["completion_tokens"].int)
}

internal class OpenAiStreamDecoder(private val includeReasoning: Boolean, private val secret: String?) : StreamDecoder {
    override var finished = false
        private set
    override var finishReason: String? = null
        private set

    override fun decode(event: SseEvent): List<StreamEvent> {
        if (event.data == "[DONE]") {
            finished = true
            return emptyList()
        }
        val json = parseJsonOrNull(event.data) ?: return emptyList()
        throwIfStreamError(json, secret)
        val out = mutableListOf<StreamEvent>()
        val choice = json["choices"][0]
        val delta = choice["delta"] ?: choice["message"]
        if (includeReasoning) {
            val reasoning = delta["reasoning"].str ?: delta["reasoning_content"].str ?: mistralThinking(delta["content"])
            if (!reasoning.isNullOrEmpty()) out += StreamEvent.Reasoning(reasoning)
        }
        val text = contentText(delta["content"]).ifEmpty { choice["text"].str.orEmpty() }
        if (text.isNotEmpty()) out += StreamEvent.Text(text)
        choice["finish_reason"].str?.let { finishReason = it }
        usageEvent(json)?.let { out += it }
        return out
    }
}

internal fun parseOpenAiResponse(json: JsonElement, includeReasoning: Boolean, secret: String?): ParsedReply {
    throwIfStreamError(json, secret)
    val choice = json["choices"][0]
    val message = choice["message"]
    val out = mutableListOf<StreamEvent>()
    if (includeReasoning) {
        val reasoning = message["reasoning_content"].str ?: message["reasoning"].str ?: mistralThinking(message["content"])
        if (!reasoning.isNullOrEmpty()) out += StreamEvent.Reasoning(reasoning)
    }
    val text = contentText(message["content"]).ifEmpty { choice["text"].str.orEmpty() }
    out += StreamEvent.Text(text)
    usageEvent(json)?.let { out += it }
    return ParsedReply(out, choice["finish_reason"].str)
}
