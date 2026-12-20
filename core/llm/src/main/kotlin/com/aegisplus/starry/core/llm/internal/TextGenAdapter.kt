package com.aegisplus.starry.core.llm.internal

import com.aegisplus.starry.core.llm.GenerationRequest
import com.aegisplus.starry.core.llm.LlmConnection
import com.aegisplus.starry.core.llm.LlmException
import com.aegisplus.starry.core.llm.ModelInfo
import com.aegisplus.starry.core.llm.StreamEvent
import com.aegisplus.starry.core.model.ApiProvider
import com.aegisplus.starry.core.model.SamplerSettings
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** ST `trimV1`: drops a trailing slash and a trailing `/v1`. */
internal fun trimV1(url: String) = url.trimEnd('/').removeSuffix("/v1")

/** ST server rewrites `localhost` to `127.0.0.1` for text completion backends. */
private fun localhostFix(url: String) = url.replaceFirst("localhost", "127.0.0.1")

/** ST `KOBOLDCPP_ORDER`. */
private val KOBOLDCPP_ORDER = listOf(6, 0, 1, 3, 4, 2, 5)

/** ST `OLLAMA_KEYS`: the only sampler keys forwarded as Ollama `options`. */
private val OLLAMA_KEYS = listOf(
    "num_predict", "num_ctx", "num_batch", "stop", "temperature", "repeat_penalty", "presence_penalty",
    "frequency_penalty", "top_k", "top_p", "tfs_z", "typical_p", "seed", "repeat_last_n", "min_p",
)

/**
 * Text Completion backends (KoboldCpp, llama.cpp, Ollama, text-generation-webui, TabbyAPI).
 * Body = ST `createTextGenGenerationData` for the samplers Starry exposes (others at ST defaults),
 * URL/streaming = ST `text-completions.js`.
 */
internal object TextGenAdapter : ProviderAdapter {

    override fun prepare(connection: LlmConnection, request: GenerationRequest): PreparedGeneration {
        val provider = connection.provider
        val (prompt, stop) = when (request) {
            is GenerationRequest.Text -> request.prompt to (request.stop + request.sampler.stopStrings)
            is GenerationRequest.Chat -> convertTextCompletionPrompt(request.messages.map { it.toWire() }) to request.sampler.stopStrings
        }
        val stops = stop.filter { it.isNotEmpty() }.distinct()
        val s = request.sampler
        val model = connection.model.trim()
        if (provider == ApiProvider.Ollama && model.isEmpty()) throw LlmException("No Ollama model selected.")
        val base = trimV1(localhostFix(connection.base))
        val params = textGenParams(provider, prompt, model, s, stops, connection.includeReasoning)

        val url = when (provider) {
            ApiProvider.LlamaCpp -> "$base/completion"
            ApiProvider.Ollama -> "$base/api/generate"
            else -> "$base/v1/completions"
        }
        val body = if (provider == ApiProvider.Ollama) {
            buildJsonObject {
                put("model", model)
                put("prompt", prompt)
                put("stream", s.streaming)
                put("keep_alive", -1)
                put("raw", true)
                put("options", JsonObject(params.filterKeys { it in OLLAMA_KEYS }))
            }
        } else {
            JsonObject(params)
        }
        val abort = if (provider == ApiProvider.KoboldCpp) HttpCall("$base/api/extra/abort", headers(connection), JsonObject(emptyMap())) else null
        return PreparedGeneration(
            call = HttpCall(url, headers(connection) + ("Content-Type" to "application/json"), body, connection.key),
            streaming = s.streaming,
            wire = if (provider == ApiProvider.Ollama) WireFormat.NdJson else WireFormat.Sse,
            newDecoder = { TextGenStreamDecoder(connection.includeReasoning, connection.key) },
            parseResponse = { json -> parseTextGenResponse(json, connection.includeReasoning, connection.key) },
            abortCall = abort,
        )
    }

    /** ST `setAdditionalHeaders` per type. */
    private fun headers(connection: LlmConnection): Map<String, String> {
        val key = connection.key ?: return emptyMap()
        return if (connection.provider == ApiProvider.Tabby) {
            mapOf("x-api-key" to key, "Authorization" to "Bearer $key")
        } else {
            mapOf("Authorization" to "Bearer $key")
        }
    }

    internal fun textGenParams(
        provider: ApiProvider,
        prompt: String,
        model: String,
        s: SamplerSettings,
        stops: List<String>,
        includeReasoning: Boolean = true,
    ): LinkedHashMap<String, JsonElement> {
        val seed = s.seed?.takeIf { it >= 0 }
        val stopArray = JsonArray(stops.map(::JsonPrimitive))
        val p = LinkedHashMap<String, JsonElement>()
        fun put(k: String, v: Any?) {
            when (v) {
                null -> Unit
                is JsonElement -> p[k] = v
                is Double -> p[k] = jsNumber(v)
                is Number -> p[k] = JsonPrimitive(v)
                is Boolean -> p[k] = JsonPrimitive(v)
                is String -> p[k] = JsonPrimitive(v)
                is List<*> -> p[k] = JsonArray(v.map { JsonPrimitive(it as Int) })
            }
        }
        val ooba = provider == ApiProvider.Ooba
        val tabby = provider == ApiProvider.Tabby
        val llamaCpp = provider == ApiProvider.LlamaCpp
        put("prompt", prompt)
        if (model.isNotEmpty()) put("model", model)
        put("max_new_tokens", s.maxTokens)
        put("max_tokens", s.maxTokens)
        put("temperature", s.temperature)
        put("top_p", s.topP)
        put("typical_p", 1)
        put("typical", 1)
        put("sampler_seed", seed)
        put("min_p", s.minP)
        put("repetition_penalty", s.repetitionPenalty)
        put("frequency_penalty", s.frequencyPenalty)
        put("presence_penalty", s.presencePenalty)
        put("top_k", s.topK)
        put("skew", 0)
        if (ooba) put("min_length", 0)
        put("min_tokens", 0)
        if (ooba) {
            put("num_beams", 1); put("length_penalty", 1); put("early_stopping", false)
        }
        put("add_bos_token", true)
        put("smoothing_factor", 0)
        put("smoothing_curve", 1)
        put("dry_allowed_length", 2)
        put("dry_multiplier", 0)
        put("dry_base", 1.75)
        put("dry_penalty_last_n", 0)
        put("max_tokens_second", 0)
        put("stopping_strings", stopArray)
        put("stop", stopArray)
        put("truncation_length", s.contextSize)
        put("ban_eos_token", false)
        put("skip_special_tokens", true)
        put("include_reasoning", includeReasoning)
        put("top_a", 0)
        put("tfs", 1)
        if (ooba) {
            put("epsilon_cutoff", 0); put("eta_cutoff", 0)
        }
        put("mirostat_mode", 0)
        put("mirostat_tau", 5)
        put("mirostat_eta", 0.1)
        if (provider == ApiProvider.KoboldCpp) put("sampler_order", KOBOLDCPP_ORDER)
        put("xtc_threshold", 0.1)
        put("xtc_probability", 0)
        put("nsigma", 0)
        put("top_n_sigma", 0)
        put("min_keep", 0)
        put("stream", s.streaming)
        if (provider == ApiProvider.KoboldCpp) put("trim_stop", true)
        if (tabby || llamaCpp) put("n", 1)
        // nonAphroditeParams
        put("rep_pen", s.repetitionPenalty)
        put("rep_pen_range", 0)
        if (tabby) put("repetition_decay", 0)
        put("repetition_penalty_range", 0)
        if (ooba) {
            put("encoder_repetition_penalty", 1); put("no_repeat_ngram_size", 0); put("penalty_alpha", 0)
        }
        if (ooba || tabby) put("temperature_last", true)
        if (tabby) put("speculative_ngram", false)
        if (ooba) put("do_sample", true)
        put("seed", seed)
        put("guidance_scale", 1)
        put("negative_prompt", "")
        put("repeat_penalty", s.repetitionPenalty)
        put("repeat_last_n", 0)
        put("n_predict", s.maxTokens)
        put("num_predict", s.maxTokens)
        put("num_ctx", s.contextSize)
        put("mirostat", 0)
        put("ignore_eos", false)
        put("rep_pen_slope", 1)
        if (llamaCpp || provider == ApiProvider.Ollama) {
            put("logit_bias", JsonArray(emptyList()))
            put("cache_prompt", true)
            put("dry_sequence_breakers", JsonArray(listOf("\n", ":", "\"", "*").map(::JsonPrimitive)))
        }
        if (provider == ApiProvider.KoboldCpp) {
            put("dry_sequence_breakers", JsonArray(listOf("\n", ":", "\"", "*").map(::JsonPrimitive)))
        }
        return p
    }

    override fun modelsCall(connection: LlmConnection): HttpCall {
        val base = trimV1(localhostFix(connection.base))
        val path = when (connection.provider) {
            ApiProvider.Tabby -> "/v1/model/list"
            ApiProvider.Ollama -> "/api/tags"
            else -> "/v1/models"
        }
        return HttpCall(base + path, headers(connection) + ("Content-Type" to "application/json"), secret = connection.key)
    }

    override fun parseModels(json: JsonElement): List<ModelInfo> {
        json["models"].arr?.let { models ->
            return models.mapNotNull { m -> m["name"].str?.let { ModelInfo(it, contextLength = null) } }
        }
        val data = json["data"].arr ?: throw LlmException("Models response is not an array.")
        return data.mapNotNull { m ->
            m["id"].str?.let { ModelInfo(it, contextLength = m["max_model_len"].int ?: m["parameters"]["max_seq_len"].int) }
        }
    }
}

/**
 * Decodes OpenAI-style completion chunks (`choices[0].text`), llama.cpp `/completion` chunks
 * (`content`, `stop`) and Ollama NDJSON lines (`response`, `thinking`, `done`).
 */
internal class TextGenStreamDecoder(private val includeReasoning: Boolean, private val secret: String?) : StreamDecoder {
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
        // ST ignores extra swipes (index > 0) for the main reply.
        if ((choice["index"].int ?: 0) > 0 || (json["index"].int ?: 0) > 0) return emptyList()
        if (includeReasoning) {
            val reasoning = choice["reasoning"].str ?: choice["thinking"].str ?: json["thinking"].str
            if (!reasoning.isNullOrEmpty()) out += StreamEvent.Reasoning(reasoning)
        }
        val text = choice["text"].str ?: json["content"].str ?: json["response"].str ?: ""
        if (text.isNotEmpty()) out += StreamEvent.Text(text)
        choice["finish_reason"].str?.let { finishReason = it }
        if (json["stop"].bool == true) {
            finished = true
            finishReason = json["stop_type"].str ?: finishReason
        }
        if (json["done"].bool == true) {
            finished = true
            finishReason = json["done_reason"].str ?: finishReason
            val prompt = json["prompt_eval_count"].int
            val completion = json["eval_count"].int
            if (prompt != null || completion != null) out += StreamEvent.Usage(prompt, completion)
        }
        json["usage"].obj?.let { u -> out += StreamEvent.Usage(u["prompt_tokens"].int, u["completion_tokens"].int) }
        return out
    }
}

/** ST `extractMessageFromData` for `textgenerationwebui`. */
internal fun parseTextGenResponse(json: JsonElement, includeReasoning: Boolean, secret: String?): ParsedReply {
    throwIfStreamError(json, secret)
    val choice = json["choices"][0]
    val out = mutableListOf<StreamEvent>()
    if (includeReasoning) {
        val reasoning = choice["reasoning"].str ?: json["thinking"].str
        if (!reasoning.isNullOrEmpty()) out += StreamEvent.Reasoning(reasoning)
    }
    val text = choice["text"].str ?: choice["message"]["content"].str ?: json["content"].str ?: json["response"].str
        ?: json[0]["content"].str ?: ""
    out += StreamEvent.Text(text)
    json["usage"].obj?.let { u -> out += StreamEvent.Usage(u["prompt_tokens"].int, u["completion_tokens"].int) }
    val reason = choice["finish_reason"].str ?: json["stop_type"].str ?: json["done_reason"].str
    return ParsedReply(out, reason)
}
