package com.aegisplus.starry.core.llm

import com.aegisplus.starry.core.llm.internal.ClaudeAdapter
import com.aegisplus.starry.core.llm.internal.GeminiAdapter
import com.aegisplus.starry.core.llm.internal.HttpEngine
import com.aegisplus.starry.core.llm.internal.OpenAiCompatibleAdapter
import com.aegisplus.starry.core.llm.internal.ProviderAdapter
import com.aegisplus.starry.core.llm.internal.SseEvent
import com.aegisplus.starry.core.llm.internal.SseParser
import com.aegisplus.starry.core.llm.internal.StreamDecoder
import com.aegisplus.starry.core.llm.internal.TextGenAdapter
import com.aegisplus.starry.core.llm.internal.WireFormat
import com.aegisplus.starry.core.llm.internal.defaultOkHttpClient
import com.aegisplus.starry.core.llm.internal.parseJsonOrNull
import com.aegisplus.starry.core.llm.internal.scrub
import com.aegisplus.starry.core.model.ApiProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.transformWhile
import okhttp3.OkHttpClient

/** [LlmClient] over OkHttp. One instance can serve every provider concurrently. */
internal class DefaultLlmClient(
    client: OkHttpClient = defaultOkHttpClient(),
    logger: ((String) -> Unit)? = null,
) : LlmClient {
    private val http = HttpEngine(client, logger)

    private fun adapterFor(provider: ApiProvider): ProviderAdapter = when (provider) {
        ApiProvider.OpenAI, ApiProvider.OpenRouter, ApiProvider.DeepSeek, ApiProvider.Groq,
        ApiProvider.XAi, ApiProvider.Mistral, ApiProvider.CustomOpenAI,
        -> OpenAiCompatibleAdapter
        ApiProvider.Claude -> ClaudeAdapter
        ApiProvider.Gemini -> GeminiAdapter
        ApiProvider.KoboldCpp, ApiProvider.LlamaCpp, ApiProvider.Ollama, ApiProvider.Ooba, ApiProvider.Tabby,
        -> TextGenAdapter
    }

    override fun stream(connection: LlmConnection, request: GenerationRequest): Flow<StreamEvent> = flow {
        checkBaseUrl(connection)
        val prepared = adapterFor(connection.provider).prepare(connection, request)
        if (!prepared.streaming) {
            val text = http.execute(prepared.call)
            val json = parseJsonOrNull(text)
                ?: throw LlmException("The API returned an invalid response: ${text.take(200)}".scrub(connection.apiKey))
            val reply = prepared.parseResponse(json)
            reply.events.forEach { emit(it) }
            emit(StreamEvent.Done(reply.finishReason))
            return@flow
        }

        val decoder = prepared.newDecoder()
        val lines = http.lines(prepared.call) {
            if (!decoder.finished) prepared.abortCall?.let(http::fireAndForget)
        }
        val events: Flow<SseEvent> = when (prepared.wire) {
            WireFormat.Sse -> lines.toSseEvents()
            WireFormat.NdJson -> lines.transform { if (it.isNotBlank()) emit(SseEvent(null, it)) }
        }
        events.decodeWith(decoder).collect { emit(it) }
        emit(StreamEvent.Done(decoder.finishReason))
    }

    override suspend fun listModels(connection: LlmConnection): List<ModelInfo> {
        checkBaseUrl(connection)
        val adapter = adapterFor(connection.provider)
        val models = mutableListOf<ModelInfo>()
        var call: com.aegisplus.starry.core.llm.internal.HttpCall? = adapter.modelsCall(connection)
        var pages = 0
        while (call != null && pages < MAX_MODEL_PAGES) {
            val text = http.execute(call)
            val json = parseJsonOrNull(text) ?: throw LlmException("The models endpoint returned an invalid response.")
            models += adapter.parseModels(json)
            call = adapter.nextModelsPage(connection, json)
            pages++
        }
        return models.distinctBy { it.id }
    }

    override suspend fun testConnection(connection: LlmConnection): ConnectionTestResult = try {
        ConnectionTestResult.Success(listModels(connection).size)
    } catch (e: CancellationException) {
        throw e
    } catch (e: LlmException) {
        ConnectionTestResult.Failure(e.message ?: "Unknown error")
    }

    private fun checkBaseUrl(connection: LlmConnection) {
        val url = connection.baseUrl.trim().ifBlank { connection.provider.defaultBaseUrl }
        if (url.isBlank()) throw LlmException("No API URL set.")
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            throw LlmException("The API URL must start with http:// or https://")
        }
    }

    private companion object {
        const val MAX_MODEL_PAGES = 20
    }
}

/** Groups lines into SSE events (see [SseParser]). */
internal fun Flow<String>.toSseEvents(): Flow<SseEvent> = flow {
    val parser = SseParser()
    collect { line -> parser.feed(line)?.let { emit(it) } }
    parser.finish()?.let { emit(it) }
}

/** Decodes events until the decoder reports the end of the reply. */
internal fun Flow<SseEvent>.decodeWith(decoder: StreamDecoder): Flow<StreamEvent> = transformWhile { event ->
    decoder.decode(event).forEach { emit(it) }
    !decoder.finished
}
