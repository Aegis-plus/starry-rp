package com.aegisplus.starry.core.llm

import com.aegisplus.starry.core.model.ApiProvider
import com.aegisplus.starry.core.model.PromptMessage
import com.aegisplus.starry.core.model.SamplerSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Where and how to connect. [apiKey] comes from SecretStore; never log it. */
data class LlmConnection(
    val provider: ApiProvider,
    val baseUrl: String,
    val apiKey: String?,
    val model: String,
)

sealed interface GenerationRequest {
    val sampler: SamplerSettings

    data class Chat(val messages: List<PromptMessage>, override val sampler: SamplerSettings) : GenerationRequest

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
        /** Default implementation. */
        fun create(): LlmClient = StubLlmClient
    }
}

/** Placeholder until agent B lands the real client. */
private object StubLlmClient : LlmClient {
    override fun stream(connection: LlmConnection, request: GenerationRequest) = flow<StreamEvent> {
        throw LlmException("LLM client not implemented yet")
    }

    override suspend fun listModels(connection: LlmConnection) = emptyList<ModelInfo>()

    override suspend fun testConnection(connection: LlmConnection) =
        ConnectionTestResult.Failure("Not implemented yet")
}
