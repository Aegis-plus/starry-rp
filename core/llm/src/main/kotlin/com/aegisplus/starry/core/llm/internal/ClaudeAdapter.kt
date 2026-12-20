package com.aegisplus.starry.core.llm.internal

import com.aegisplus.starry.core.llm.GenerationRequest
import com.aegisplus.starry.core.llm.LlmConnection
import com.aegisplus.starry.core.llm.LlmException
import com.aegisplus.starry.core.llm.ModelInfo
import com.aegisplus.starry.core.llm.StreamEvent
import com.aegisplus.starry.core.model.PromptMessage
import com.aegisplus.starry.core.model.Role
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

internal const val ANTHROPIC_VERSION = "2023-06-01"

/** Beta flags ST always sends (`sendClaudeRequest`). */
internal const val ANTHROPIC_BETAS = "output-128k-2025-02-19,context-1m-2025-08-07"

/** Anthropic Messages API, ported from ST `sendClaudeRequest` + `convertClaudeMessages`. */
internal object ClaudeAdapter : ProviderAdapter {

    private val LIMITED_SAMPLING = Regex("^claude-(opus-4-1|sonnet-4-5|haiku-4-5|opus-4-5|opus-4-6|sonnet-4-6)")
    private val NO_PREFILL = Regex("^claude-(opus-4-6|sonnet-4-6|opus-4-7|opus-4-8)")
    private val NO_SAMPLING = Regex("^claude-(opus-4-7|opus-4-8)")
    private val FABLE = Regex("claude-fable")
    private val CLAUDE_5 = Regex("claude-(opus-5|sonnet-5)")

    override fun prepare(connection: LlmConnection, request: GenerationRequest): PreparedGeneration {
        val key = connection.key ?: throw LlmException("Claude API key is missing.")
        val chat = when (request) {
            is GenerationRequest.Chat -> request
            is GenerationRequest.Text -> GenerationRequest.Chat(
                listOf(PromptMessage(Role.User, request.prompt)),
                request.sampler.copy(stopStrings = (request.stop + request.sampler.stopStrings).distinct()),
            )
        }
        val model = connection.model.trim()
        if (model.isEmpty()) throw LlmException("No model selected.")
        val s = chat.sampler
        val names = PromptNames(charName = chat.charName, userName = chat.userName)
        val prompt = convertClaudeMessages(chat.messages.map { it.toWire() }, chat.assistantPrefill, connection.useSystemPrompt, names)

        val isFable = FABLE.containsMatchIn(model)
        val isClaude5 = CLAUDE_5.containsMatchIn(model)
        val noPrefill = NO_PREFILL.containsMatchIn(model) || isFable || isClaude5
        val noSampling = NO_SAMPLING.containsMatchIn(model) || isFable || isClaude5
        val limitedSampling = LIMITED_SAMPLING.containsMatchIn(model)
        // Reasoning effort "auto" (ST default): only Fable / Claude 5 get an explicit thinking block.
        val adaptiveSummary = (isFable || isClaude5) && connection.includeReasoning

        var sendTemperature = true
        var sendTopP = true
        var sendTopK = true
        if (limitedSampling) {
            if (s.topP < 1) sendTemperature = false else sendTopP = false
        }
        if (noSampling) {
            sendTemperature = false; sendTopP = false; sendTopK = false
        }
        if ((adaptiveSummary || noPrefill) && prompt.messages.isNotEmpty() && prompt.messages.last().role == "assistant") {
            prompt.messages.last().role = "user"
        }

        val body = buildJsonObject {
            if (connection.useSystemPrompt) {
                putJsonArray("system") {
                    prompt.systemPrompt.forEach { text -> addJsonObject { put("type", "text"); put("text", text) } }
                }
            }
            putJsonArray("messages") {
                prompt.messages.forEach { m ->
                    addJsonObject {
                        put("role", m.role)
                        putJsonArray("content") {
                            m.texts.forEach { text -> addJsonObject { put("type", "text"); put("text", text) } }
                        }
                    }
                }
            }
            put("model", model)
            put("max_tokens", s.maxTokens)
            putJsonArray("stop_sequences") { customStops(s.stopStrings).forEach { add(it) } }
            if (sendTemperature) putNumber("temperature", s.temperature)
            if (sendTopP) putNumber("top_p", s.topP)
            if (sendTopK) put("top_k", s.topK)
            put("stream", s.streaming)
            if (adaptiveSummary) {
                putJsonObject("thinking") { put("type", "adaptive"); put("display", "summarized") }
            }
        }

        return PreparedGeneration(
            call = HttpCall("${connection.base}/messages", headers(key, json = true), body, key),
            streaming = s.streaming,
            newDecoder = { ClaudeStreamDecoder(connection.includeReasoning, key) },
            parseResponse = { json -> parseClaudeResponse(json, connection.includeReasoning, key) },
        )
    }

    private fun headers(key: String, json: Boolean) = buildMap {
        if (json) put("Content-Type", "application/json")
        put("anthropic-version", ANTHROPIC_VERSION)
        put("x-api-key", key)
        if (json) put("anthropic-beta", ANTHROPIC_BETAS)
    }

    override fun modelsCall(connection: LlmConnection): HttpCall {
        val key = connection.key ?: throw LlmException("Claude API key is missing.")
        return HttpCall("${connection.base}/models?limit=1000", headers(key, json = false), secret = key)
    }

    override fun nextModelsPage(connection: LlmConnection, json: JsonElement): HttpCall? {
        if (json["has_more"].bool != true) return null
        val last = json["last_id"].str ?: return null
        val key = connection.key ?: return null
        return HttpCall("${connection.base}/models?limit=1000&after_id=$last", headers(key, json = false), secret = key)
    }

    override fun parseModels(json: JsonElement): List<ModelInfo> =
        json["data"].arr.orEmpty().mapNotNull { m ->
            val id = m["id"].str ?: return@mapNotNull null
            ModelInfo(id, displayName = m["display_name"].str)
        }
}

internal class ClaudeStreamDecoder(private val includeReasoning: Boolean, private val secret: String?) : StreamDecoder {
    override var finished = false
        private set
    override var finishReason: String? = null
        private set
    private var inputTokens: Int? = null

    override fun decode(event: SseEvent): List<StreamEvent> {
        val json = parseJsonOrNull(event.data) ?: return emptyList()
        val type = json["type"].str ?: event.event
        if (type == "error") throwIfStreamError(json, secret)
        return when (type) {
            "message_start" -> {
                inputTokens = json["message"]["usage"]["input_tokens"].int
                emptyList()
            }
            "content_block_delta" -> {
                val delta = json["delta"]
                val text = delta["text"].str
                val thinking = delta["thinking"].str
                when {
                    !text.isNullOrEmpty() -> listOf(StreamEvent.Text(text))
                    !thinking.isNullOrEmpty() && includeReasoning -> listOf(StreamEvent.Reasoning(thinking))
                    else -> emptyList()
                }
            }
            "message_delta" -> {
                json["delta"]["stop_reason"].str?.let { finishReason = it }
                val output = json["usage"]["output_tokens"].int
                if (output != null || inputTokens != null) listOf(StreamEvent.Usage(inputTokens, output)) else emptyList()
            }
            "message_stop" -> {
                finished = true
                emptyList()
            }
            else -> emptyList()
        }
    }
}

internal fun parseClaudeResponse(json: JsonElement, includeReasoning: Boolean, secret: String?): ParsedReply {
    throwIfStreamError(json, secret)
    val content = json["content"].arr.orEmpty()
    val out = mutableListOf<StreamEvent>()
    if (includeReasoning) {
        val thinking = content.filter { it["type"].str == "thinking" }.mapNotNull { it["thinking"].str }.joinToString("\n\n")
        if (thinking.isNotEmpty()) out += StreamEvent.Reasoning(thinking)
    }
    out += StreamEvent.Text(content.filter { it["type"].str == "text" }.mapNotNull { it["text"].str }.joinToString("\n\n"))
    val usage = json["usage"] as? JsonObject
    if (usage != null) out += StreamEvent.Usage(usage["input_tokens"].int, usage["output_tokens"].int)
    return ParsedReply(out, json["stop_reason"].str)
}
