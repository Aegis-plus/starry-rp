package com.aegisplus.starry.core.prompt

import com.aegisplus.starry.core.model.ApiFamily
import com.aegisplus.starry.core.model.Character
import com.aegisplus.starry.core.model.ChatMessage
import com.aegisplus.starry.core.model.GenerationType
import com.aegisplus.starry.core.model.Persona
import com.aegisplus.starry.core.model.PromptMessage
import com.aegisplus.starry.core.model.Role
import com.aegisplus.starry.core.model.SamplerSettings
import com.aegisplus.starry.core.prompt.macro.MacroVariables
import com.aegisplus.starry.core.prompt.template.StTemplates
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
    /** Chat id (ST chat file name); seeds `{{pick}}`. */
    val chatId: String = "",
    /** Chat-local variables (`chat_metadata.variables`); macros may change them. */
    val localVariables: MacroVariables = MacroVariables(),
    /** Global variables; macros may change them. */
    val globalVariables: MacroVariables = MacroVariables(),
    /** World Info text before/after the character definitions (F2). */
    val worldInfoBefore: String = "",
    val worldInfoAfter: String = "",
    /** Author's Note text (F2); empty = none. */
    val authorsNote: String = "",
    /** 0 in prompt, 1 in chat, 2 before prompt. */
    val authorsNotePosition: Int = 1,
    val authorsNoteDepth: Int = 4,
    val authorsNoteRole: Role = Role.System,
    /** Quiet prompt (background generation instruction). */
    val quietPrompt: String = "",
    /** Whether the backend supports assistant prefill (Claude), for continue-prefill. */
    val supportsAssistantPrefill: Boolean = false,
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

    /** Stop strings for a Text Completion request, in ST order (empty list for Chat Completion customs). */
    fun stoppingStrings(request: PromptRequest): List<String> = emptyList()

    companion object {
        /** Default implementation. */
        fun create(): PromptEngine = StPromptEngine()
    }
}

/** Reply split into reasoning (`<think>...</think>` or similar) and visible content. */
data class ParsedReasoning(val reasoning: String?, val content: String)

/**
 * ST reasoning parsing (`public/scripts/reasoning.js`, default template prefix `<think>`,
 * suffix `</think>`).
 */
object ReasoningParser {
    const val DEFAULT_PREFIX = "<think>"
    const val DEFAULT_SUFFIX = "</think>"

    /**
     * `parseReasoningFromString(str, { strict })`: in strict mode the block must start the text
     * (after whitespace). An unclosed block at the start is treated as all reasoning.
     */
    fun parse(text: String, prefix: String = DEFAULT_PREFIX, suffix: String = DEFAULT_SUFFIX, strict: Boolean = true): ParsedReasoning {
        val regex = Regex((if (strict) "^\\s*?" else "") + Regex.escape(prefix) + "(.*?)" + Regex.escape(suffix), RegexOption.DOT_MATCHES_ALL)
        val m = regex.find(text)
        if (m != null) {
            val content = text.removeRange(m.range)
            return ParsedReasoning(m.groupValues[1].trim(), content.trim())
        }
        val trimmed = text.trimStart()
        if (trimmed.startsWith(prefix)) return ParsedReasoning(trimmed.removePrefix(prefix).trim(), "")
        return ParsedReasoning(null, text)
    }

    /** Incremental parser for streamed text: feed deltas, read [reasoning] and [content]. */
    class Streaming(private val prefix: String = DEFAULT_PREFIX, private val suffix: String = DEFAULT_SUFFIX) {
        private val raw = StringBuilder()

        /** Reasoning so far, null if the reply has no reasoning block. */
        var reasoning: String? = null
            private set

        /** Visible content so far. */
        var content: String = ""
            private set

        /** True while inside an unclosed reasoning block. */
        var isThinking: Boolean = false
            private set

        fun feed(delta: String) {
            raw.append(delta)
            val text = raw.toString()
            val lead = text.trimStart()
            when {
                lead.isEmpty() -> Unit
                lead.startsWith(prefix) -> {
                    val body = lead.substring(prefix.length)
                    val end = body.indexOf(suffix)
                    if (end < 0) {
                        isThinking = true
                        reasoning = body.trim()
                        content = ""
                    } else {
                        isThinking = false
                        reasoning = body.substring(0, end).trim()
                        content = body.substring(end + suffix.length).trimStart()
                    }
                }
                prefix.startsWith(lead) -> {
                    // Could still become a reasoning block; hold back.
                    content = ""
                }
                else -> {
                    isThinking = false
                    content = text
                }
            }
        }
    }
}

/** Names of built-in templates, for pickers in the UI. */
object BuiltInTemplates {
    val instructTemplateNames: List<String> get() = StTemplates.instructNames
    val contextTemplateNames: List<String> get() = StTemplates.contextNames
    val promptPresetNames: List<String> = listOf("Default")
}
