package com.aegisplus.starry.core.prompt.template

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** ST instruct template (`default/content/presets/instruct/<name>.json`). */
data class InstructTemplate(
    val name: String,
    val inputSequence: String = "",
    val outputSequence: String = "",
    val lastOutputSequence: String = "",
    val systemSequence: String = "",
    val stopSequence: String = "",
    val wrap: Boolean = true,
    val macro: Boolean = true,
    /** "none" | "force" | "always" */
    val namesBehavior: String = "force",
    val firstOutputSequence: String = "",
    val skipExamples: Boolean = false,
    val outputSuffix: String = "",
    val inputSuffix: String = "",
    val systemSuffix: String = "",
    val userAlignmentMessage: String = "",
    val systemSameAsUser: Boolean = false,
    val lastSystemSequence: String = "",
    val firstInputSequence: String = "",
    val lastInputSequence: String = "",
    val sequencesAsStopStrings: Boolean = true,
    val storyStringPrefix: String = "",
    val storyStringSuffix: String = "",
)

/** ST context template (story string + separators + context-scoped flags). */
data class ContextTemplate(
    val name: String,
    val storyString: String,
    val exampleSeparator: String = "***",
    val chatStart: String = "***",
    val useStopStrings: Boolean = false,
    val namesAsStopStrings: Boolean = true,
    /** 0 = in prompt, 1 = in chat (`extension_prompt_types`). */
    val storyStringPosition: Int = 0,
    val storyStringDepth: Int = 1,
    val storyStringRole: Int = 0,
    val alwaysForceName2: Boolean = true,
    val trimSentences: Boolean = false,
    val singleLine: Boolean = false,
)

/** ST system prompt preset. */
data class SystemPromptTemplate(val name: String, val content: String, val postHistory: String = "")

/** One prompt of a Chat Completion preset (Prompt Manager). */
data class PresetPrompt(
    val identifier: String,
    val name: String = identifier,
    /** null when the preset entry has no role (markers). */
    val role: String? = null,
    val content: String = "",
    val systemPrompt: Boolean = false,
    val marker: Boolean = false,
    /** 0 = relative, 1 = absolute (in-chat). */
    val injectionPosition: Int = 0,
    val injectionDepth: Int = 4,
    val injectionOrder: Int = 100,
    val forbidOverrides: Boolean = false,
    val injectionTrigger: List<String> = emptyList(),
)

data class PromptOrderEntry(val identifier: String, val enabled: Boolean)

/** The parts of an ST Chat Completion preset (`presets/openai/<name>.json`) the prompt builder uses. */
data class ChatCompletionPreset(
    val name: String,
    val prompts: List<PresetPrompt>,
    /** Order for the global strategy (`character_id` 100001). */
    val order: List<PromptOrderEntry>,
    val impersonationPrompt: String = "",
    val newChatPrompt: String = "[Start a new Chat]",
    val newGroupChatPrompt: String = "",
    val newExampleChatPrompt: String = "[Example Chat]",
    val continueNudgePrompt: String = "[Continue your last message without repeating its original content.]",
    val groupNudgePrompt: String = "",
    val wiFormat: String = "{0}",
    val scenarioFormat: String = "{{scenario}}",
    val personalityFormat: String = "{{personality}}",
    val sendIfEmpty: String = "",
    val assistantPrefill: String = "",
    val continuePrefill: Boolean = false,
    val continuePostfix: String = " ",
    /** -1 none, 0 default, 1 completion (`name` field), 2 content prefix. */
    val namesBehavior: Int = 0,
    val squashSystemMessages: Boolean = false,
)

/** Built-in templates copied from SillyTavern 1.19.1 `default/content/presets`. */
object StTemplates {
    private val json = Json { ignoreUnknownKeys = true }

    private fun read(path: String): String? =
        StTemplates::class.java.classLoader.getResourceAsStream("st/$path")?.use { it.readBytes().decodeToString() }

    private val index: JsonObject by lazy { json.parseToJsonElement(read("index.json") ?: "{}").jsonObject }

    private fun names(kind: String): List<String> =
        (index[kind] as? JsonArray)?.map { it.jsonPrimitive.content } ?: emptyList()

    val instructNames: List<String> by lazy { names("instruct") }
    val contextNames: List<String> by lazy { names("context") }
    val systemPromptNames: List<String> by lazy { names("sysprompt") }

    private fun obj(kind: String, name: String): JsonObject? =
        read("$kind/$name.json")?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }

    private fun JsonObject.str(key: String, def: String = ""): String =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: def

    private fun JsonObject.bool(key: String, def: Boolean): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull ?: def

    private fun JsonObject.int(key: String, def: Int): Int = (this[key] as? JsonPrimitive)?.intOrNull ?: def

    private val instructCache = HashMap<String, InstructTemplate?>()
    private val contextCache = HashMap<String, ContextTemplate?>()

    fun instruct(name: String): InstructTemplate? = synchronized(instructCache) {
        instructCache.getOrPut(name) { obj("instruct", name)?.let(::parseInstruct) }
    }

    fun parseInstruct(o: JsonObject) = InstructTemplate(
        name = o.str("name"),
        inputSequence = o.str("input_sequence"),
        outputSequence = o.str("output_sequence"),
        lastOutputSequence = o.str("last_output_sequence"),
        systemSequence = o.str("system_sequence"),
        stopSequence = o.str("stop_sequence"),
        wrap = o.bool("wrap", true),
        macro = o.bool("macro", true),
        namesBehavior = o.str("names_behavior", "force"),
        firstOutputSequence = o.str("first_output_sequence"),
        skipExamples = o.bool("skip_examples", false),
        outputSuffix = o.str("output_suffix"),
        inputSuffix = o.str("input_suffix"),
        systemSuffix = o.str("system_suffix"),
        userAlignmentMessage = o.str("user_alignment_message"),
        systemSameAsUser = o.bool("system_same_as_user", false),
        lastSystemSequence = o.str("last_system_sequence"),
        firstInputSequence = o.str("first_input_sequence"),
        lastInputSequence = o.str("last_input_sequence"),
        sequencesAsStopStrings = o.bool("sequences_as_stop_strings", true),
        storyStringPrefix = o.str("story_string_prefix"),
        storyStringSuffix = o.str("story_string_suffix"),
    )

    fun context(name: String): ContextTemplate? = synchronized(contextCache) {
        contextCache.getOrPut(name) {
            obj("context", name)?.let { o ->
                ContextTemplate(
                    name = o.str("name", name),
                    storyString = o.str("story_string"),
                    exampleSeparator = o.str("example_separator"),
                    chatStart = o.str("chat_start"),
                    useStopStrings = o.bool("use_stop_strings", false),
                    namesAsStopStrings = o.bool("names_as_stop_strings", true),
                    storyStringPosition = o.int("story_string_position", 0),
                    storyStringDepth = o.int("story_string_depth", 1),
                    storyStringRole = o.int("story_string_role", 0),
                    alwaysForceName2 = o.bool("always_force_name2", true),
                    trimSentences = o.bool("trim_sentences", false),
                    singleLine = o.bool("single_line", false),
                )
            }
        }
    }

    val defaultContext: ContextTemplate by lazy { context("Default")!! }

    fun systemPrompt(name: String): SystemPromptTemplate? = obj("sysprompt", name)?.let {
        SystemPromptTemplate(it.str("name", name), it.str("content"), it.str("post_history"))
    }

    /** ST's default system prompt (`power_user.sysprompt` defaults). */
    val defaultSystemPrompt: SystemPromptTemplate by lazy { systemPrompt("Neutral - Chat")!! }

    val defaultChatPreset: ChatCompletionPreset by lazy { parseChatPreset(read("openai/Default.json")!!, "Default") }

    fun chatPreset(name: String?): ChatCompletionPreset =
        if (name == null || name == "Default") defaultChatPreset else defaultChatPreset

    /** Parses an ST Chat Completion preset JSON (as exported by ST). */
    fun parseChatPreset(text: String, name: String): ChatCompletionPreset {
        val o = json.parseToJsonElement(text).jsonObject
        val prompts = (o["prompts"] as? JsonArray).orEmpty().mapNotNull { el ->
            val p = el as? JsonObject ?: return@mapNotNull null
            PresetPrompt(
                identifier = p.str("identifier"),
                name = p.str("name", p.str("identifier")),
                role = (p["role"] as? JsonPrimitive)?.takeIf { it.isString }?.content,
                content = p.str("content"),
                systemPrompt = p.bool("system_prompt", false),
                marker = p.bool("marker", false),
                injectionPosition = p.int("injection_position", 0),
                injectionDepth = p.int("injection_depth", 4),
                injectionOrder = p.int("injection_order", 100),
                forbidOverrides = p.bool("forbid_overrides", false),
                injectionTrigger = (p["injection_trigger"] as? JsonArray).orEmpty().map { it.jsonPrimitive.content },
            )
        }
        val orders = (o["prompt_order"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val order = (orders.firstOrNull { it.idString() == "100001" } ?: orders.firstOrNull())
            ?.get("order")?.jsonArray.orEmpty()
            .mapNotNull { it as? JsonObject }
            .map { PromptOrderEntry(it.str("identifier"), it.bool("enabled", true)) }
        return ChatCompletionPreset(
            name = name,
            prompts = prompts,
            order = order,
            impersonationPrompt = o.str("impersonation_prompt"),
            newChatPrompt = o.str("new_chat_prompt", "[Start a new Chat]"),
            newGroupChatPrompt = o.str("new_group_chat_prompt"),
            newExampleChatPrompt = o.str("new_example_chat_prompt", "[Example Chat]"),
            continueNudgePrompt = o.str("continue_nudge_prompt"),
            groupNudgePrompt = o.str("group_nudge_prompt"),
            wiFormat = o.str("wi_format", "{0}"),
            scenarioFormat = o.str("scenario_format", "{{scenario}}"),
            personalityFormat = o.str("personality_format", "{{personality}}"),
            sendIfEmpty = o.str("send_if_empty"),
            assistantPrefill = o.str("assistant_prefill"),
            continuePrefill = o.bool("continue_prefill", false),
            continuePostfix = o.str("continue_postfix", " "),
            namesBehavior = o.int("names_behavior", 0),
            squashSystemMessages = o.bool("squash_system_messages", false),
        )
    }

    private fun JsonObject.idString(): String = (this["character_id"] as? JsonPrimitive)?.content.orEmpty()

    @Suppress("unused")
    private fun JsonElement?.orEmptyArray() = (this as? JsonArray) ?: JsonArray(emptyList())

    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
}
