package com.aegisplus.starry.core.prompt

import com.aegisplus.starry.core.model.ApiFamily
import com.aegisplus.starry.core.model.Character
import com.aegisplus.starry.core.model.ChatMessage
import com.aegisplus.starry.core.model.GenerationType
import com.aegisplus.starry.core.model.Persona
import com.aegisplus.starry.core.model.PromptMessage
import com.aegisplus.starry.core.model.Role
import com.aegisplus.starry.core.model.SamplerSettings
import java.time.ZonedDateTime

/**
 * Everything the prompt engine needs for one generation.
 * F1 CONTRACT (owner: agent C). May only gain new parameters WITH defaults.
 */
data class PromptRequest(
    val character: Character,
    /** The user's persona; its name is `{{user}}`. */
    val persona: Persona,
    /**
     * Chat history oldest first, as stored (hidden messages included; the engine skips them).
     * For [GenerationType.Swipe]/[GenerationType.Regenerate] the caller has already REMOVED the
     * message being regenerated. For [GenerationType.Continue] the last message is the one continued.
     */
    val history: List<ChatMessage>,
    val type: GenerationType,
    val family: ApiFamily,
    val sampler: SamplerSettings,
    /** Model id, for `{{model}}` and tokenizer choice. */
    val model: String = "",
    /** Chat Completion preset name (Prompt Manager); null = ST "Default". */
    val promptPreset: String? = null,
    /** Text Completion instruct template name; null = instruct off. */
    val instructTemplate: String? = null,
    /** Text Completion context template name; null = ST "Default". */
    val contextTemplate: String? = null,
    /** Overrides the main system prompt; null = preset's. */
    val systemPrompt: String? = null,
    /** Clock for `{{time}}`, `{{date}}`, ... */
    val now: ZonedDateTime = ZonedDateTime.now(),
)

/** A ready-to-send prompt. */
sealed interface BuiltPrompt {
    val tokenCount: Int

    data class Chat(val messages: List<PromptMessage>, override val tokenCount: Int) : BuiltPrompt

    data class Text(val prompt: String, val stop: List<String>, override val tokenCount: Int) : BuiltPrompt
}

/**
 * F1 CONTRACT (owner: agent C). Builds the final prompt exactly like SillyTavern would for the
 * same input (Prompt Manager order for Chat Completion, story string + instruct for Text Completion,
 * macros, context-size trimming).
 */
interface PromptEngine {
    fun build(request: PromptRequest): BuiltPrompt

    /**
     * Cleans a finished reply like ST does after generation (e.g. trims "{{char}}:" prefix,
     * stop strings, trailing incomplete text per settings). [raw] has no reasoning block.
     */
    fun cleanReply(raw: String, request: PromptRequest): String

    companion object {
        /** Default implementation. */
        fun create(): PromptEngine = StubPromptEngine
    }
}

/** Placeholder until agent C lands the real engine. */
private object StubPromptEngine : PromptEngine {
    override fun build(request: PromptRequest): BuiltPrompt {
        val msgs = buildList {
            add(PromptMessage(Role.System, request.character.description))
            request.history.filterNot { it.hidden }.forEach {
                add(PromptMessage(if (it.role == com.aegisplus.starry.core.model.MessageRole.User) Role.User else Role.Assistant, it.text))
            }
        }
        return when (request.family) {
            ApiFamily.ChatCompletion -> BuiltPrompt.Chat(msgs, 0)
            ApiFamily.TextCompletion -> BuiltPrompt.Text(msgs.joinToString("\n") { it.content }, emptyList(), 0)
        }
    }

    override fun cleanReply(raw: String, request: PromptRequest) = raw.trim()
}

/** Reply split into reasoning (`<think>...</think>` or similar) and visible content. */
data class ParsedReasoning(val reasoning: String?, val content: String)

/** F1 CONTRACT (owner: agent C). ST reasoning auto-parse (default prefix `<think>\n`, suffix `\n</think>`). */
object ReasoningParser {
    fun parse(text: String): ParsedReasoning = ParsedReasoning(null, text)
}

/** F1 CONTRACT (owner: agent C). Names of built-in templates, for pickers in the UI. */
object BuiltInTemplates {
    val instructTemplateNames: List<String> = emptyList()
    val contextTemplateNames: List<String> = emptyList()
    val promptPresetNames: List<String> = listOf("Default")
}
