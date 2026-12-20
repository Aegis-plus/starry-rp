package com.aegisplus.starry.core.llm

import com.aegisplus.starry.core.model.ApiProvider
import com.aegisplus.starry.core.model.PromptMessage
import com.aegisplus.starry.core.model.SamplerSettings
import kotlinx.coroutines.flow.Flow

/** Where and how to connect. [apiKey] comes from SecretStore; never log it. */
data class LlmConnection(
    val provider: ApiProvider,
    val baseUrl: String,
    val apiKey: String?,
    val model: String,
    /**
     * Claude / Gemini: send leading system messages as the API's system prompt
     * (ST `use_sysprompt`, default off: system messages become user messages).
     */
    val useSystemPrompt: Boolean = false,
    /** Ask for and emit the API's separate reasoning (ST `show_thoughts`, default on). */
    val includeReasoning: Boolean = true,
)

sealed interface GenerationRequest {
    val sampler: SamplerSettings

    data class Chat(
        val messages: List<PromptMessage>,
        override val sampler: SamplerSettings,
        /** Claude: text the reply is forced to start with (ST `assistant_prefill`); empty = none. */
        val assistantPrefill: String = "",
        /** `{{user}}`, used to prefix example dialogue for APIs without `name` support. */
        val userName: String = "",
        /** `{{char}}`, used to prefix example dialogue for APIs without `name` support. */
        val charName: String = "",
    ) : GenerationRequest

    data class Text(val prompt: String, val stop: List<String>, override val sampler: SamplerSettings) : GenerationRequest
}

/** Events of one generation. Non-streaming requests emit one [Text] then [Done]. */
sealed interface StreamEvent {
    data class Text(val delta: String) : StreamEvent

    /** Reasoning sent in a separate field by the API (`reasoning_content`, Claude thinking, ...). */
    data class Reasoning(val delta: String) : StreamEvent

    data class Usage(val promptTokens: Int?, val completionTokens: Int?) : StreamEvent

    data class Done(val finishReason: String?) : StreamEvent
}

/** A request failed. [message] is user-readable and never contains the API key. */
class LlmException(message: String, val httpStatus: Int? = null, cause: Throwable? = null) :
    Exception(message, cause)

data class ModelInfo(val id: String, val displayName: String? = null, val contextLength: Int? = null)

sealed interface ConnectionTestResult {
    data class Success(val modelCount: Int?) : ConnectionTestResult

    data class Failure(val message: String) : ConnectionTestResult
}

/**
 * F1 CONTRACT (owner: agent B). One entry point for every provider in [ApiProvider].
 * Cancelling the collecting coroutine must abort the HTTP request.
 * Errors are thrown from the flow as [LlmException].
 */
interface LlmClient {
    fun stream(connection: LlmConnection, request: GenerationRequest): Flow<StreamEvent>

    suspend fun listModels(connection: LlmConnection): List<ModelInfo>

    suspend fun testConnection(connection: LlmConnection): ConnectionTestResult

    companion object {
        /**
         * Default implementation (OkHttp). [logger] receives one line per request with
         * secrets redacted; null = no logging.
         */
        fun create(logger: ((String) -> Unit)? = null): LlmClient = DefaultLlmClient(logger = logger)
    }
}
