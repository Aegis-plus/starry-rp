package com.aegisplus.starry.core.llm.internal

import com.aegisplus.starry.core.model.PromptMessage

/*
 * Ports of SillyTavern's src/prompt-converters.js (text-only parts; tools and media come later).
 * The functions copy their input; ST mutates in place, which has the same result for the caller.
 */

/** ST `PROMPT_PLACEHOLDER` default (config `promptPlaceholder`). */
internal const val PROMPT_PLACEHOLDER = "Let's get started."

internal data class WireMessage(
    var role: String,
    var content: String,
    var name: String? = null,
    /** DeepSeek prefix completion (`"prefix": true` on the last assistant message). */
    var prefix: Boolean = false,
)

internal fun PromptMessage.toWire() = WireMessage(role.stName, content, name?.takeIf { it.isNotEmpty() })

/** ST `PromptNames`. Group names are not supported yet (no group chats in F1). */
internal data class PromptNames(
    val charName: String = "",
    val userName: String = "",
    val groupNames: List<String> = emptyList(),
) {
    fun startsWithGroupName(message: String) = groupNames.any { message.startsWith("$it: ") }
}

private fun WireMessage.applyExampleNames(names: PromptNames) {
    if (role == "system" && name == "example_assistant") {
        if (names.charName.isNotEmpty() && !content.startsWith("${names.charName}: ") && !names.startsWithGroupName(content)) {
            content = "${names.charName}: $content"
        }
    }
    if (role == "system" && name == "example_user") {
        if (names.userName.isNotEmpty() && !content.startsWith("${names.userName}: ")) {
            content = "${names.userName}: $content"
        }
    }
}

/** ST `mergeMessages`: squash consecutive same-role messages, drop names (prefixing content). */
internal fun mergeMessages(
    input: List<WireMessage>,
    names: PromptNames,
    strict: Boolean = false,
    placeholders: Boolean = false,
    single: Boolean = false,
): MutableList<WireMessage> {
    val messages = input.map { it.copy() }
    messages.forEach { m ->
        m.applyExampleNames(names)
        val n = m.name
        if (!n.isNullOrEmpty() && m.role != "system") {
            if (!m.content.startsWith("$n: ")) m.content = "$n: ${m.content}"
        }
        if (m.role == "tool") m.role = "user"
        if (single) {
            if (m.role == "assistant") {
                if (names.charName.isNotEmpty() && !m.content.startsWith("${names.charName}: ") && !names.startsWithGroupName(m.content)) {
                    m.content = "${names.charName}: ${m.content}"
                }
            }
            if (m.role == "user") {
                if (names.userName.isNotEmpty() && !m.content.startsWith("${names.userName}: ")) {
                    m.content = "${names.userName}: ${m.content}"
                }
            }
            m.role = "user"
        }
        m.name = null
    }

    val merged = mutableListOf<WireMessage>()
    messages.forEach { m ->
        val last = merged.lastOrNull()
        if (last != null && last.role == m.role && m.content.isNotEmpty() && m.role != "tool") {
            last.content += "\n\n" + m.content
        } else {
            merged += m
        }
    }

    if (merged.isEmpty()) merged += WireMessage("user", PROMPT_PLACEHOLDER)

    if (strict) {
        for (i in merged.indices) {
            if (i > 0 && merged[i].role == "system") merged[i].role = "user"
        }
        if (merged.isNotEmpty() && placeholders) {
            if (merged[0].role == "system" && (merged.size == 1 || merged[1].role != "user")) {
                merged.add(1, WireMessage("user", PROMPT_PLACEHOLDER))
            } else if (merged[0].role != "system" && merged[0].role != "user") {
                merged.add(0, WireMessage("user", PROMPT_PLACEHOLDER))
            }
        }
        return mergeMessages(merged, names, strict = false, placeholders = placeholders, single = false)
    }
    return merged
}

/** ST `addAssistantPrefix`: marks a trailing assistant message as a prefill. */
internal fun addAssistantPrefix(messages: MutableList<WireMessage>): MutableList<WireMessage> {
    if (messages.isNotEmpty() && messages.last().role == "assistant") messages.last().prefix = true
    return messages
}

/** ST `convertMistralMessages` (text only, prefix disabled as in ST's default config). */
internal fun convertMistralMessages(input: List<WireMessage>, names: PromptNames): List<WireMessage> {
    val messages = input.map { it.copy() }
    messages.forEach { m ->
        if (m.role == "system" && m.name == "example_assistant") {
            m.applyExampleNames(names)
            m.name = null
        }
        if (m.role == "system" && m.name == "example_user") {
            m.applyExampleNames(names)
            m.name = null
        }
        val n = m.name
        if (!n.isNullOrEmpty() && m.role != "system" && !m.content.startsWith("$n: ")) {
            m.content = "$n: ${m.content}"
            m.name = null
        }
    }
    for (i in 0 until messages.size - 1) {
        if (messages[i].role == "assistant" && messages[i + 1].role == "system") messages[i + 1].role = "user"
    }
    return messages
}

/** ST `convertXAIMessages`. */
internal fun convertXaiMessages(input: List<WireMessage>, names: PromptNames): List<WireMessage> {
    val messages = input.map { it.copy() }
    messages.forEach { m ->
        if (m.name.isNullOrEmpty() || m.role == "user") return@forEach
        val charCondition = names.charName.isNotEmpty() && !m.content.startsWith("${names.charName}: ") &&
            !names.startsWithGroupName(m.content)
        val matches = when {
            m.role == "assistant" -> charCondition
            m.role == "system" && m.name == "example_assistant" -> charCondition
            m.role == "system" && m.name == "example_user" ->
                names.userName.isNotEmpty() && !m.content.startsWith("${names.userName}: ")
            else -> false
        }
        if (matches) {
            val prefix = if (m.role == "system" && m.name == "example_user") names.userName else names.charName
            m.content = "$prefix: ${m.content}"
        }
        m.name = null
    }
    return messages
}

/** Claude message: role + text blocks. */
internal data class ClaudeMessage(var role: String, val texts: MutableList<String>)

internal data class ClaudePrompt(val messages: MutableList<ClaudeMessage>, val systemPrompt: List<String>)

/** ST `convertClaudeMessages` (text only). */
internal fun convertClaudeMessages(
    input: List<WireMessage>,
    prefillString: String,
    useSysPrompt: Boolean,
    names: PromptNames,
): ClaudePrompt {
    val messages = input.map { it.copy() }.toMutableList()
    val systemPrompt = mutableListOf<String>()
    if (useSysPrompt) {
        var i = 0
        while (i < messages.size) {
            if (messages[i].role != "system") break
            messages[i].applyExampleNames(names)
            systemPrompt += messages[i].content
            i++
        }
        repeat(i) { messages.removeAt(0) }
        if (messages.isEmpty()) messages.add(0, WireMessage("user", PROMPT_PLACEHOLDER))
    }

    val converted = messages.map { m ->
        if (m.role == "system") {
            m.applyExampleNames(names)
            m.role = "user"
            m.name = null
        }
        val n = m.name
        if (!n.isNullOrEmpty()) m.content = "$n: ${m.content}"
        ClaudeMessage(m.role, mutableListOf(m.content))
    }.toMutableList()

    if (prefillString.isNotEmpty()) {
        converted += ClaudeMessage("assistant", mutableListOf(prefillString.trimEnd()))
    }

    val merged = mutableListOf<ClaudeMessage>()
    converted.forEach { m ->
        val last = merged.lastOrNull()
        if (last != null && last.role == m.role) last.texts.addAll(m.texts) else merged += m
    }
    return ClaudePrompt(merged, systemPrompt)
}

/** Gemini content: role (`user`/`model`) + text parts. */
internal data class GoogleContent(val role: String, val parts: MutableList<String>)

internal data class GooglePrompt(val contents: List<GoogleContent>, val systemInstruction: List<String>)

/** ST `convertGooglePrompt` (text only). */
internal fun convertGooglePrompt(
    input: List<WireMessage>,
    model: String,
    useSysPrompt: Boolean,
    names: PromptNames,
): GooglePrompt {
    val messages = input.map { it.copy() }.toMutableList()
    val sysPrompt = mutableListOf<String>()
    if (useSysPrompt) {
        while (messages.size > 1 && messages[0].role == "system") {
            messages[0].applyExampleNames(names)
            sysPrompt += messages[0].content
            messages.removeAt(0)
        }
    }

    val noPrefillModel = Regex("""gemini-3\.[67]-flash|gemini-3\.5-flash-lite""").containsMatchIn(model)
    val contents = mutableListOf<GoogleContent>()
    messages.forEachIndexed { index, m ->
        when (m.role) {
            "system", "tool" -> m.role = "user"
            "assistant" -> m.role = if (noPrefillModel && index == messages.size - 1) "user" else "model"
        }
        var text = m.content
        val n = m.name
        if (!n.isNullOrEmpty()) {
            when (n) {
                "example_user" ->
                    if (names.userName.isNotEmpty() && !text.startsWith("${names.userName}: ")) text = "${names.userName}: $text"
                "example_assistant" ->
                    if (names.charName.isNotEmpty() && !text.startsWith("${names.charName}: ") && !names.startsWithGroupName(text)) {
                        text = "${names.charName}: $text"
                    }
                else -> if (!text.startsWith("$n: ")) text = "$n: $text"
            }
        }
        if (index > 0 && contents.isNotEmpty() && m.role == contents.last().role) {
            // ST: `if (part.text)` — empty text parts are dropped when merging.
            if (text.isNotEmpty()) {
                val parts = contents.last().parts
                if (parts.isNotEmpty()) parts[0] = parts[0] + "\n\n" + text else parts += text
            }
        } else {
            contents += GoogleContent(m.role, mutableListOf(text))
        }
    }
    return GooglePrompt(contents, sysPrompt)
}

/** ST `convertTextCompletionPrompt`: chat messages → one prompt string. */
internal fun convertTextCompletionPrompt(messages: List<WireMessage>): String =
    messages.joinToString("\n") { m ->
        when {
            m.role == "system" && m.name == null -> "System: ${m.content}"
            m.role == "system" -> "${m.name}: ${m.content}"
            else -> "${m.role}: ${m.content}"
        }
    } + "\nassistant:"
