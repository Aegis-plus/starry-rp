package com.aegisplus.starry.core.prompt.macro

import java.time.Instant
import java.time.ZonedDateTime
import kotlin.random.Random

/** `env.names` of ST's MacroEnv. */
internal data class MacroNames(
    val user: String,
    val char: String,
    val group: String,
    val groupNotMuted: String,
    val notChar: String,
)

/**
 * Character card fields as macros see them (`env.character`), already macro-substituted with
 * `baseChatReplace` like ST's `getCharacterCardFieldsLazy()`. Values are computed lazily.
 */
internal class CharacterFields(
    charPrompt: () -> String,
    charInstruction: () -> String,
    description: () -> String,
    personality: () -> String,
    scenario: () -> String,
    persona: () -> String,
    mesExamplesRaw: () -> String,
    version: () -> String,
    charDepthPrompt: () -> String,
    creatorNotes: () -> String,
    firstMessage: () -> String,
    alternateGreetings: () -> List<String>,
) {
    val charPrompt by lazy(charPrompt)
    val charInstruction by lazy(charInstruction)
    val description by lazy(description)
    val personality by lazy(personality)
    val scenario by lazy(scenario)
    val persona by lazy(persona)
    val mesExamplesRaw by lazy(mesExamplesRaw)
    val version by lazy(version)
    val charDepthPrompt by lazy(charDepthPrompt)
    val creatorNotes by lazy(creatorNotes)
    val firstMessage by lazy(firstMessage)
    val alternateGreetings by lazy(alternateGreetings)
}

/** A per-call macro (`dynamicMacros` of `substituteParams`). Keys are matched case-insensitively. */
internal sealed interface DynamicMacro {
    data class Value(val value: String) : DynamicMacro
    class Function(val fn: () -> String) : DynamicMacro
}

/** One chat message as the chat macros see it (`chat[]` in ST). */
internal data class MacroChatMessage(
    val mes: String,
    val isUser: Boolean,
    /** ST `is_system` (hidden messages). */
    val isSystem: Boolean,
    val sendDate: Instant? = null,
    val swipeCount: Int = 1,
    val swipeId: Int = 0,
)

/** Instruct/context/system-prompt values exposed by the instruct macros. */
internal data class MacroInstructValues(
    val instructEnabled: Boolean = false,
    val storyStringPrefix: String = "",
    val storyStringSuffix: String = "",
    val inputSequence: String = "",
    val inputSuffix: String = "",
    val outputSequence: String = "",
    val outputSuffix: String = "",
    val systemSequence: String = "",
    val systemSuffix: String = "",
    val firstOutputSequence: String = "",
    val lastOutputSequence: String = "",
    val stopSequence: String = "",
    val userAlignmentMessage: String = "",
    val lastSystemSequence: String = "",
    val firstInputSequence: String = "",
    val lastInputSequence: String = "",
    val syspromptEnabled: Boolean = true,
    val syspromptContent: String = "",
    val preferCharacterPrompt: Boolean = true,
    val exampleSeparator: String = "",
    val chatStart: String = "",
)

/**
 * The global application state ST's macros read (chat, variables, clock, settings).
 * One instance per prompt build.
 */
internal class MacroState(
    val chat: List<MacroChatMessage> = emptyList(),
    val localVariables: MacroVariables = MacroVariables(),
    val globalVariables: MacroVariables = MacroVariables(),
    val now: ZonedDateTime = ZonedDateTime.now(),
    /** `chat_metadata.main_chat ?? getCurrentChatId()`; hashed to seed `{{pick}}`. */
    val chatId: String = "",
    val pickRerollSeed: String? = null,
    val maxContext: Int = 8192,
    val maxResponse: Int = 300,
    /** ST `main_api`: "openai" for Chat Completion, "textgenerationwebui" for Text Completion. */
    val mainApi: String = "openai",
    val instruct: MacroInstructValues = MacroInstructValues(),
    val input: String = "",
    val lastGenerationType: String = "",
    val outlets: Map<String, String> = emptyMap(),
    val random: Random = Random.Default,
    /** Formats `{{mesExamples}}` (parseMesExamples + instruct formatting); args: raw, user, char. */
    val formatMesExamples: (String, String, String) -> String = { raw, _, _ -> raw },
    /** `lastInContextMessageId` from chat metadata. */
    val firstIncludedMessageId: Int? = null,
) {
    /** Words collected by `{{banned "..."}}` for Text Completion backends. */
    val bannedWords: MutableList<String> = mutableListOf()
}

/** The environment of one `evaluate()` run (ST's `MacroEnv`). */
internal class MacroEnv(
    val content: String,
    val names: MacroNames,
    /** Null when `replaceCharacterCard` is false: card macros then resolve to "". */
    val character: CharacterFields?,
    val model: String,
    /** One-shot `{{original}}` provider; null when no original was given. */
    val original: (() -> String)?,
    val postProcess: (String) -> String,
    /** Lower-cased keys. */
    val dynamicMacros: Map<String, DynamicMacro>,
    val state: MacroState,
) {
    val contentHash: Long = StHash.getStringHash(content)
}
