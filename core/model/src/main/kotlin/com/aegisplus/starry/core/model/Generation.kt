package com.aegisplus.starry.core.model

/** What a generation is for. Mirrors SillyTavern `Generate(type)`. */
enum class GenerationType { Normal, Regenerate, Swipe, Continue, Impersonate, Quiet }

/** One message of a chat-completion prompt, after macros are substituted. */
data class PromptMessage(
    val role: Role,
    val content: String,
    /** Optional speaker name (OpenAI `name` field), e.g. for example dialogue. */
    val name: String? = null,
)

/**
 * Sampler and length settings sent with a request.
 * Defaults follow SillyTavern's defaults for Chat Completion.
 */
data class SamplerSettings(
    val temperature: Double = 1.0,
    val topP: Double = 1.0,
    /** 0 = disabled. */
    val topK: Int = 0,
    /** 0 = disabled. */
    val minP: Double = 0.0,
    val frequencyPenalty: Double = 0.0,
    val presencePenalty: Double = 0.0,
    /** Text completion only. 1.0 = disabled. */
    val repetitionPenalty: Double = 1.0,
    /** Max tokens of the reply ("Response length"). */
    val maxTokens: Int = 300,
    /** Context size in tokens ("Context size"), prompt + reply. */
    val contextSize: Int = 8192,
    val streaming: Boolean = true,
    /** null or negative = random. */
    val seed: Long? = null,
    /** Extra stop strings set by the user. */
    val stopStrings: List<String> = emptyList(),
)
