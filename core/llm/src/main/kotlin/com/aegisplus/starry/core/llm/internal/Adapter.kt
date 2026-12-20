package com.aegisplus.starry.core.llm.internal

import com.aegisplus.starry.core.llm.GenerationRequest
import com.aegisplus.starry.core.llm.LlmConnection
import com.aegisplus.starry.core.llm.LlmException
import com.aegisplus.starry.core.llm.ModelInfo
import com.aegisplus.starry.core.llm.StreamEvent
import kotlinx.serialization.json.JsonElement

internal enum class WireFormat {
    /** Server-Sent Events (`data: {...}`). */
    Sse,

    /** One JSON object per line (Ollama). */
    NdJson,
}

/** Stateful decoder for one streamed reply. */
internal interface StreamDecoder {
    /** Decodes one SSE event / NDJSON line. */
    fun decode(event: SseEvent): List<StreamEvent>

    /** True once the server signalled the end (`[DONE]`, `message_stop`, `"stop": true`, ...). */
    val finished: Boolean

    val finishReason: String?
}

/** Everything needed to run one generation. */
internal class PreparedGeneration(
    val call: HttpCall,
    val streaming: Boolean,
    val wire: WireFormat = WireFormat.Sse,
    val newDecoder: () -> StreamDecoder,
    /** Parses a non-streaming reply into events (without the final [StreamEvent.Done]). */
    val parseResponse: (JsonElement) -> ParsedReply,
    /** Sent when a stream is cancelled before it finished (KoboldCpp abort). */
    val abortCall: HttpCall? = null,
)

internal data class ParsedReply(val events: List<StreamEvent>, val finishReason: String?)

/** One API family. */
internal interface ProviderAdapter {
    fun prepare(connection: LlmConnection, request: GenerationRequest): PreparedGeneration

    fun modelsCall(connection: LlmConnection): HttpCall

    fun parseModels(json: JsonElement): List<ModelInfo>

    /** Extra page of models, for paginated lists; null = done. */
    fun nextModelsPage(connection: LlmConnection, json: JsonElement): HttpCall? = null
}

/** Throws when a streamed JSON chunk carries an error object (ST `tryParseStreamingError`). */
internal fun throwIfStreamError(json: JsonElement?, secret: String?) {
    val error = json["error"] ?: return
    if (error is kotlinx.serialization.json.JsonNull) return
    val message = error["message"].str ?: error.str ?: error.toString()
    throw LlmException(message.scrub(secret))
}

internal fun String.trimTrailingSlash(): String = trimEnd('/')

/** `baseUrl` of the connection or the provider default, without a trailing slash. */
internal val LlmConnection.base: String
    get() = baseUrl.trim().ifBlank { provider.defaultBaseUrl }.trimTrailingSlash()

internal val LlmConnection.key: String? get() = apiKey?.trim()?.takeIf { it.isNotEmpty() }

/** ST `getCustomStoppingStrings(limit)`: non-empty strings, first [limit]. */
internal fun customStops(strings: List<String>, limit: Int? = null): List<String> {
    val nonEmpty = strings.filter { it.isNotEmpty() }
    return if (limit == null) nonEmpty else nonEmpty.take(limit)
}
