package com.aegisplus.starry.core.prompt

import com.aegisplus.starry.core.model.ApiFamily
import com.aegisplus.starry.core.model.ChatMessage
import com.aegisplus.starry.core.model.GenerationType
import com.aegisplus.starry.core.model.MessageRole
import com.aegisplus.starry.core.model.PersonaPosition
import com.aegisplus.starry.core.model.PromptMessage
import com.aegisplus.starry.core.model.Role
import com.aegisplus.starry.core.prompt.macro.CharacterFields
import com.aegisplus.starry.core.prompt.macro.MacroChatMessage
import com.aegisplus.starry.core.prompt.macro.MacroInstructValues
import com.aegisplus.starry.core.prompt.macro.MacroNames
import com.aegisplus.starry.core.prompt.macro.MacroState
import com.aegisplus.starry.core.prompt.macro.MacroVariables
import com.aegisplus.starry.core.prompt.macro.Macros
import com.aegisplus.starry.core.prompt.template.ChatCompletionPreset
import com.aegisplus.starry.core.prompt.template.ContextTemplate
import com.aegisplus.starry.core.prompt.template.InstructTemplate
import com.aegisplus.starry.core.prompt.template.PresetPrompt
import com.aegisplus.starry.core.prompt.template.StTemplates
import com.aegisplus.starry.core.prompt.tokenizer.TokenCounter

/**
 * Port of SillyTavern 1.19.1's prompt building (`Generate()` in `public/script.js`,
 * `prepareOpenAIMessages` & co. in `public/scripts/openai.js`, `instruct-mode.js`).
 *
 * Settings not exposed by [PromptRequest] use ST's defaults: no World Info / Author's Note /
 * regex (F2+), `names_behavior` from the preset, `prefer_character_prompt` and
 * `prefer_character_jailbreak` on, `pin_examples`/`collapse_newlines`/`strip_examples` off,
 * `token_padding` 64, reasoning not added to prompts.
 */
internal class StPromptEngine(
    private val tokenizerFor: (String) -> TokenCounter = TokenCounter::forModel,
) : PromptEngine {

    override fun build(request: PromptRequest): BuiltPrompt {
        val b = Build(request, tokenizerFor(request.model))
        return when (request.family) {
            ApiFamily.ChatCompletion -> b.chatCompletion()
            ApiFamily.TextCompletion -> b.textCompletion()
        }
    }

    override fun cleanReply(raw: String, request: PromptRequest): String =
        Build(request, tokenizerFor(request.model)).cleanUpMessage(raw)

    /** Stop strings to send with a Text Completion request (also used by [cleanReply]). */
    override fun stoppingStrings(request: PromptRequest): List<String> =
        Build(request, tokenizerFor(request.model)).getStoppingStrings()
}

/** A ST chat item as `Generate()` sees it (`coreChat` entries). */
private data class Item(
    val name: String?,
    val isUser: Boolean,
    var mes: String,
    val isNarrator: Boolean = false,
    val injected: Boolean = false,
)

/** An extension prompt (`extension_prompts[key]`). */
private data class ExtPrompt(val key: String, val value: String, val position: Int, val depth: Int, val role: Int)

private const val EXT_IN_PROMPT = 0
private const val EXT_IN_CHAT = 1
private const val EXT_BEFORE_PROMPT = 2

private class Build(val req: PromptRequest, val tokens: TokenCounter) {
    val type = req.type
    val isImpersonate = type == GenerationType.Impersonate
    val isContinue = type == GenerationType.Continue
    val isChat = req.family == ApiFamily.ChatCompletion
    val name1 = req.persona.name
    val name2 = req.character.name

    val instruct: InstructTemplate? = if (isChat) null else req.instructTemplate?.let { StTemplates.instruct(it) }
    val isInstruct = instruct != null
    val ctx: ContextTemplate = (if (isChat) null else req.contextTemplate?.let { StTemplates.context(it) }) ?: StTemplates.defaultContext
    val preset: ChatCompletionPreset = StTemplates.chatPreset(req.promptPreset)
    val sysprompt = StTemplates.defaultSystemPrompt.let { if (req.systemPrompt != null) it.copy(content = req.systemPrompt) else it }

    /** Visible chat as ST `chat[]` (hidden = `is_system`). */
    val chat: List<ChatMessage> = req.history

    val macros: Macros = run {
        val c = req.character
        val names = MacroNames(user = name1, char = name2, group = name2, groupNotMuted = name2, notChar = name1)
        val state = MacroState(
            chat = chat.map {
                MacroChatMessage(it.text, it.role == MessageRole.User, it.hidden, it.sendDate, it.swipes.size, it.activeSwipe)
            },
            localVariables = req.localVariables,
            globalVariables = req.globalVariables,
            now = req.now,
            chatId = req.chatId,
            maxContext = req.sampler.contextSize,
            maxResponse = req.sampler.maxTokens,
            mainApi = if (isChat) "openai" else "textgenerationwebui",
            instruct = instructMacroValues(),
            input = "",
            lastGenerationType = typeName(),
            formatMesExamples = { raw, _, _ -> formatMesExamplesMacro(raw) },
        )
        lateinit var self: Macros
        fun bcr(s: String) = self.baseChatReplace(s)
        val fields = CharacterFields(
            charPrompt = { bcr(c.systemPrompt.trim()) },
            charInstruction = { bcr(c.postHistoryInstructions.trim()) },
            description = { bcr(c.description.trim()) },
            personality = { bcr(c.personality.trim()) },
            scenario = { bcr(c.scenario.trim()) },
            persona = { bcr(req.persona.description.trim()) },
            mesExamplesRaw = { bcr(c.messageExamples.trim()) },
            version = { c.characterVersion },
            charDepthPrompt = { bcr(c.depthPrompt.prompt.trim()) },
            creatorNotes = { bcr(c.creatorNotes.trim()) },
            firstMessage = { bcr(c.firstMessage.trim()) },
            alternateGreetings = { c.alternateGreetings.map { bcr(it.trim()) } },
        )
        self = Macros(names, fields, state, req.model)
        self
    }

    fun sub(s: String?, original: String? = null, n1: String? = null, n2: String? = null) =
        macros.substitute(s, original = original, nameUserOverride = n1, nameCharOverride = n2)

    fun bcr(s: String?) = macros.baseChatReplace(s)

    private fun typeName() = when (type) {
        GenerationType.Normal -> "normal"
        GenerationType.Regenerate -> "regenerate"
        GenerationType.Swipe -> "swipe"
        GenerationType.Continue -> "continue"
        GenerationType.Impersonate -> "impersonate"
        GenerationType.Quiet -> "quiet"
    }

    private fun instructMacroValues(): MacroInstructValues {
        val i = instruct
        return MacroInstructValues(
            instructEnabled = i != null,
            storyStringPrefix = i?.storyStringPrefix.orEmpty(),
            storyStringSuffix = i?.storyStringSuffix.orEmpty(),
            inputSequence = i?.inputSequence.orEmpty(),
            inputSuffix = i?.inputSuffix.orEmpty(),
            outputSequence = i?.outputSequence.orEmpty(),
            outputSuffix = i?.outputSuffix.orEmpty(),
            systemSequence = i?.systemSequence.orEmpty(),
            systemSuffix = i?.systemSuffix.orEmpty(),
            firstOutputSequence = i?.firstOutputSequence.orEmpty(),
            lastOutputSequence = i?.lastOutputSequence.orEmpty(),
            stopSequence = i?.stopSequence.orEmpty(),
            userAlignmentMessage = i?.userAlignmentMessage.orEmpty(),
            lastSystemSequence = i?.lastSystemSequence.orEmpty(),
            firstInputSequence = i?.firstInputSequence.orEmpty(),
            lastInputSequence = i?.lastInputSequence.orEmpty(),
            syspromptEnabled = true,
            syspromptContent = sysprompt.content,
            preferCharacterPrompt = true,
            exampleSeparator = ctx.exampleSeparator,
            chatStart = ctx.chatStart,
        )
    }

    // ------------------------------------------------------------------ card fields (getCharacterCardFields)

    val description by lazy { bcr(req.character.description.trim()) }
    val personality by lazy { bcr(req.character.personality.trim()) }
    val scenario by lazy { bcr(req.character.scenario.trim()) }
    val persona by lazy { bcr(req.persona.description.trim()) }
    val mesExamples by lazy { bcr(req.character.messageExamples.trim()) }
    val cardSystem by lazy { bcr(req.character.systemPrompt.trim()) }
    val cardJailbreak by lazy { bcr(req.character.postHistoryInstructions.trim()) }
    val charDepthPrompt by lazy { bcr(req.character.depthPrompt.prompt.trim()) }

    // ------------------------------------------------------------------ extension prompts

    val extPrompts: List<ExtPrompt> by lazy {
        buildList {
            if (charDepthPrompt.isNotEmpty()) {
                add(ExtPrompt("DEPTH_PROMPT", charDepthPrompt, EXT_IN_CHAT, req.character.depthPrompt.depth, req.character.depthPrompt.role.stValue))
            }
            val p = req.persona
            if (p.description.isNotEmpty()) {
                when (p.position) {
                    PersonaPosition.AtDepth -> add(ExtPrompt("PERSONA_DESCRIPTION", p.description, EXT_IN_CHAT, p.depth, p.role.stValue))
                    // Author's Note is not in F1: ST then injects the persona alone where the note would go
                    // (default note position: in chat, depth 4, system).
                    PersonaPosition.AuthorsNoteTop, PersonaPosition.AuthorsNoteBottom ->
                        add(ExtPrompt("2_floating_prompt", p.description + "\n", EXT_IN_CHAT, 4, 0))
                    else -> Unit
                }
            }
            if (req.authorsNote.isNotEmpty()) {
                add(ExtPrompt("2_floating_prompt", req.authorsNote, req.authorsNotePosition, req.authorsNoteDepth, req.authorsNoteRole.stValue))
            }
        }.sortedBy { it.key }
    }

    /** `getExtensionPrompt(position, depth, separator, role, wrap)`. */
    fun getExtensionPrompt(position: Int, depth: Int? = null, separator: String = "\n", role: Int? = null, wrap: Boolean = true): String {
        var values = extPrompts
            .filter { it.position == position && it.value.isNotEmpty() }
            .filter { depth == null || it.depth == depth }
            .filter { role == null || it.role == role }
            .joinToString(separator) { it.value.jsTrim() }
        if (wrap && values.isNotEmpty() && !values.startsWith(separator)) values = separator + values
        if (wrap && values.isNotEmpty() && !values.endsWith(separator)) values += separator
        if (values.isNotEmpty()) values = sub(values)
        return values
    }

    // ------------------------------------------------------------------ examples

    /** `parseMesExamples(examplesStr, isInstruct)`. */
    fun parseMesExamples(examples: String, instructMode: Boolean): List<String> {
        var s = examples
        if (s.isEmpty() || s == "<START>") return emptyList()
        if (!s.startsWith("<START>")) s = "<START>\n" + s.jsTrim()
        val exampleSeparator = if (ctx.exampleSeparator.isNotEmpty()) "${sub(ctx.exampleSeparator)}\n" else ""
        val heading = if (isChat || instructMode) "<START>\n" else exampleSeparator
        return s.split(Regex("<START>", RegexOption.IGNORE_CASE)).drop(1).map { "$heading${it.jsTrim()}\n" }
    }

    private fun formatMesExamplesMacro(raw: String): String {
        val parsed = parseMesExamples(raw, isInstruct)
        if (parsed.isEmpty()) return ""
        return if (!isInstruct) parsed.joinToString("") else formatInstructModeExamples(parsed).joinToString("")
    }

    /** `parseExampleIntoIndividual` (no group). */
    fun parseExampleIntoIndividual(block: String): List<Triple<String, String, String>> {
        val result = ArrayList<Triple<String, String, String>>() // role, content, name
        val lines = block.split("\n")
        val cur = ArrayList<String>()
        var inUser = false
        var inBot = false
        fun addMsg(name: String, systemName: String) {
            val parsed = cur.joinToString("\n").replaceFirst("$name:", "").jsTrim()
            result += Triple("system", parsed, systemName)
            cur.clear()
        }
        for (i in 1 until lines.size) {
            val line = lines[i]
            if (line.startsWith("$name1:")) {
                inUser = true
                if (inBot) addMsg(name2, "example_assistant")
                inBot = false
            } else if (line.startsWith("$name2:")) {
                inBot = true
                if (inUser) addMsg(name1, "example_user")
                inUser = false
            }
            cur += line
        }
        if (inUser) addMsg(name1, "example_user") else if (inBot) addMsg(name2, "example_assistant")
        return result
    }

    // ------------------------------------------------------------------ instruct formatting

    private fun instructSub(s: String, n1: String = name1, n2: String = name2) =
        if (instruct!!.macro) sub(s, n1 = n1, n2 = n2) else s

    fun formatInstructModeChat(name: String?, mes: String, isUser: Boolean, isNarrator: Boolean, forceOutput: Int?): String {
        val i = instruct!!
        val includeNames = if (isNarrator) false else i.namesBehavior == "always"
        val prefixRaw = when {
            isNarrator -> if (i.systemSameAsUser) i.inputSequence else i.systemSequence
            isUser -> when (forceOutput) {
                FORCE_FIRST -> i.firstInputSequence.ifEmpty { i.inputSequence }
                FORCE_LAST -> i.lastInputSequence.ifEmpty { i.inputSequence }
                else -> i.inputSequence
            }
            else -> when (forceOutput) {
                FORCE_FIRST -> i.firstOutputSequence.ifEmpty { i.outputSequence }
                FORCE_LAST -> i.lastOutputSequence.ifEmpty { i.outputSequence }
                else -> i.outputSequence
            }
        }
        val suffixRaw = when {
            isNarrator -> if (i.systemSameAsUser) i.inputSuffix else i.systemSuffix
            isUser -> i.inputSuffix
            else -> i.outputSuffix
        }
        var prefix = prefixRaw
        var suffix = suffixRaw
        if (i.macro) {
            prefix = sub(prefix, n1 = name1, n2 = name2).replace(NAME_RE, (name ?: "").ifEmpty { "System" })
            suffix = sub(suffix, n1 = name1, n2 = name2).replace(NAME_RE, (name ?: "").ifEmpty { "System" })
        }
        if (suffix.isEmpty() && i.wrap) suffix = "\n"
        val separator = if (i.wrap) "\n" else ""
        val parts = if (includeNames && !name.isNullOrEmpty()) listOf(prefix, "$name: $mes$suffix") else listOf(prefix, mes + suffix)
        return parts.filter { it.isNotEmpty() }.joinToString(separator)
    }

    fun formatInstructModeStoryString(storyString: String): String {
        if (storyString.isEmpty()) return ""
        val i = instruct!!
        var s = storyString
        val apply = ctx.storyStringPosition != EXT_IN_CHAT
        val separator = if (i.wrap) "\n" else ""
        if (apply && i.storyStringPrefix.isNotEmpty()) s = sub(i.storyStringPrefix).replace(NAME_RE, "System") + separator + s
        if (apply && i.storyStringSuffix.isNotEmpty()) s += sub(i.storyStringSuffix)
        return s
    }

    fun formatInstructModeExamples(examples: List<String>): List<String> {
        val i = instruct!!
        val heading = if (ctx.exampleSeparator.isNotEmpty()) "${sub(ctx.exampleSeparator)}\n" else ""
        if (i.skipExamples) return examples.map { it.replaceFirst(Regex("<START>\n", RegexOption.IGNORE_CASE), heading) }
        val includeNames = i.namesBehavior == "always"
        var inputPrefix = i.inputSequence
        var outputPrefix = i.outputSequence
        var inputSuffix = i.inputSuffix
        var outputSuffix = i.outputSuffix
        if (i.macro) {
            inputPrefix = sub(inputPrefix, n1 = name1, n2 = name2).replace(NAME_RE, name1)
            outputPrefix = sub(outputPrefix, n1 = name1, n2 = name2).replace(NAME_RE, name2)
            inputSuffix = sub(inputSuffix, n1 = name1, n2 = name2).replace(NAME_RE, name1)
            outputSuffix = sub(outputSuffix, n1 = name1, n2 = name2).replace(NAME_RE, name2)
            if (inputSuffix.isEmpty() && i.wrap) inputSuffix = "\n"
            if (outputSuffix.isEmpty() && i.wrap) outputSuffix = "\n"
        }
        val separator = if (i.wrap) "\n" else ""
        val out = ArrayList<String>()
        for (item in examples) {
            val cleaned = item.replaceFirst(Regex("<START>", RegexOption.IGNORE_CASE), "{Example Dialogue:}").replace("\r", "")
            val block = parseExampleIntoIndividual(cleaned)
            if (block.isEmpty()) continue
            if (heading.isNotEmpty()) out += heading
            for ((_, content, exName) in block) {
                val isUser = exName == "example_user"
                val includeThis = includeNames || (i.namesBehavior == "force" && isUser)
                val prefix = if (isUser) inputPrefix else outputPrefix
                val suffix = if (isUser) inputSuffix else outputSuffix
                val nm = if (isUser) name1 else name2
                val text = if (includeThis) "$nm: $content" else content
                out += listOf(prefix, text + suffix).filter { it.isNotEmpty() }.joinToString(separator)
            }
        }
        if (out.isEmpty()) return examples.map { it.replaceFirst(Regex("<START>\n", RegexOption.IGNORE_CASE), heading) }
        return out
    }

    fun formatInstructModePrompt(name: String): String {
        val i = instruct!!
        val includeNames = name.isNotEmpty() && i.namesBehavior == "always"
        var sequence = if (isImpersonate) i.lastInputSequence.ifEmpty { i.inputSequence } else i.lastOutputSequence.ifEmpty { i.outputSequence }
        var nameFiller = ""
        if (includeNames && i.lastOutputSequence.isNotEmpty() && i.outputSequence.isNotEmpty() && sequence == i.lastOutputSequence &&
            i.outputSequence.last().isWhitespace() && !i.lastOutputSequence.last().isWhitespace()
        ) {
            nameFiller = i.outputSequence.takeLast(1)
        }
        if (i.macro) sequence = sub(sequence, n1 = name1, n2 = name2).replace(NAME_RE, name.ifEmpty { "System" })
        val separator = if (i.wrap) "\n" else ""
        val text = if (includeNames) "$separator$sequence$separator$nameFiller$name:" else separator + sequence
        return (if (i.wrap) text.trimEnd() else text) + (if (includeNames) "" else separator)
    }

    /** `formatMessageHistoryItem`. */
    fun formatHistoryItem(item: Item, forceOutput: Int?): String {
        val characterName = item.name?.ifEmpty { null } ?: name2
        val itemName = if (item.isUser) item.name else characterName
        var text = if (!item.name.isNullOrEmpty() && !item.isNarrator) "$itemName: ${item.mes}\n" else "${item.mes}\n"
        if (isInstruct) text = formatInstructModeChat(itemName, item.mes, item.isUser, item.isNarrator, forceOutput)
        return text
    }

    // ------------------------------------------------------------------ stopping strings

    fun getInstructStoppingSequences(): List<String> {
        val result = ArrayList<String>()
        val i = instruct
        if (i != null) {
            fun add(seq: String) {
                if (seq.isNotEmpty() && seq.isNotBlank()) {
                    val wrapped = if (i.wrap) "\n$seq" else seq
                    result += if (i.macro) sub(wrapped) else wrapped
                }
            }
            val combined = mutableListOf(i.stopSequence)
            if (i.sequencesAsStopStrings) {
                combined += listOf(
                    i.inputSequence.replace(NAME_RE, name1),
                    i.outputSequence.replace(NAME_RE, name2),
                    i.firstOutputSequence.replace(NAME_RE, name2),
                    i.lastOutputSequence.replace(NAME_RE, name2),
                    i.systemSequence.replace(NAME_RE, "System"),
                    i.lastSystemSequence.replace(NAME_RE, "System"),
                )
            }
            combined.joinToString("\n").split("\n").distinct().forEach(::add)
        }
        if (ctx.useStopStrings) {
            if (ctx.chatStart.isNotEmpty()) result += "\n${sub(ctx.chatStart)}"
            if (ctx.exampleSeparator.isNotEmpty()) result += "\n${sub(ctx.exampleSeparator)}"
        }
        return result
    }

    private fun customStoppingStrings(): List<String> = req.sampler.stopStrings.map { sub(it) }.filter { it.isNotEmpty() }

    fun getStoppingStrings(): List<String> {
        if (isChat) return customStoppingStrings()
        val result = ArrayList<String>()
        if (ctx.namesAsStopStrings) {
            val charString = "\n$name2:"
            val userString = "\n$name1:"
            result += if (isImpersonate) charString else userString
            result += userString
            if (isContinue && chat.lastOrNull()?.role == MessageRole.User) result += charString
        }
        result += getInstructStoppingSequences()
        result += customStoppingStrings()
        if (ctx.singleLine) result.add(0, "\n")
        return result.filter { it.isNotEmpty() }.distinct()
    }

    // ------------------------------------------------------------------ core chat

    private fun coreChat(): MutableList<Item> {
        val firstSubstituted = chat.firstOrNull()?.let { sub(it.text) }
        return chat.mapIndexedNotNull { index, m ->
            if (m.hidden) return@mapIndexedNotNull null
            Item(
                name = m.senderName,
                isUser = m.role == MessageRole.User,
                mes = if (index == 0) firstSubstituted!! else m.text,
                isNarrator = m.role == MessageRole.System,
            )
        }.toMutableList()
    }

    private fun countPadded(s: String) = tokens.count(s) + TOKEN_PADDING

    // ================================================================== TEXT COMPLETION

    fun textCompletion(): BuiltPrompt.Text {
        val coreChat = coreChat()
        val maxContext = req.sampler.contextSize - req.sampler.maxTokens
        var forceName2 = ctx.alwaysForceName2
        if (isImpersonate) forceName2 = false

        var mesExamplesArray = parseMesExamples(mesExamples, isInstruct)
        val mesExamplesRawArray = mesExamplesArray.toList()
        if (isInstruct) mesExamplesArray = formatInstructModeExamples(mesExamplesArray)

        val system = run {
            var s = if (cardSystem.isNotEmpty()) sub(cardSystem, original = sysprompt.content) else bcr(sysprompt.content)
            if (isInstruct) s = sub(s, original = sysprompt.content)
            s
        }
        val beforeAnchor = getExtensionPrompt(EXT_BEFORE_PROMPT)
        val afterAnchor = getExtensionPrompt(EXT_IN_PROMPT)
        val params = mapOf(
            "description" to description,
            "personality" to personality,
            "persona" to if (req.persona.position == PersonaPosition.InPrompt) persona else "",
            "scenario" to scenario,
            "system" to system,
            "char" to name2,
            "user" to name1,
            "wiBefore" to req.worldInfoBefore,
            "wiAfter" to req.worldInfoAfter,
            "loreBefore" to req.worldInfoBefore,
            "loreAfter" to req.worldInfoAfter,
            "anchorBefore" to beforeAnchor.jsTrim(),
            "anchorAfter" to afterAnchor.jsTrim(),
            "mesExamples" to mesExamplesArray.joinToString(""),
            "mesExamplesRaw" to mesExamplesRawArray.joinToString(""),
        )
        val storyString = renderStoryString(params)
        var combinedStoryString = if (isInstruct) formatInstructModeStoryString(storyString) else storyString
        val extraInjections = ArrayList<ExtPrompt>()
        if (ctx.storyStringPosition == EXT_IN_CHAT) {
            extraInjections += ExtPrompt("STORY_STRING", combinedStoryString, EXT_IN_CHAT, ctx.storyStringDepth, ctx.storyStringRole)
            combinedStoryString = ""
        }

        var injectedIndices = doChatInject(coreChat, extraInjections)

        val jailbreak = if (cardJailbreak.isNotEmpty()) sub(cardJailbreak, original = sysprompt.postHistory) else bcr(sysprompt.postHistory)
        if (jailbreak.isNotEmpty()) {
            if (isContinue) {
                coreChat.add(coreChat.size - 1, Item(null, true, jailbreak))
            } else {
                coreChat.add(Item(null, true, jailbreak))
                injectedIndices = injectedIndices.map { it + 1 }.toMutableList()
            }
        }

        val chat2 = ArrayList<String>(List(coreChat.size) { "" })
        var userMessageIndices = ArrayList<Int>()
        val lastUserMessageIndex = coreChat.indexOfLast { it.isUser }
        run {
            var i = coreChat.size - 1
            var j = 0
            while (i >= 0) {
                chat2[i] = formatHistoryItem(coreChat[j], null)
                if (j == 0 && isInstruct) chat2[i] = formatHistoryItem(coreChat[j], FORCE_FIRST)
                if (lastUserMessageIndex >= 0 && j == lastUserMessageIndex && isInstruct && !isImpersonate) {
                    chat2[i] = formatHistoryItem(coreChat[j], FORCE_LAST)
                }
                if (i == 0 && isContinue) {
                    val formatToken = "\u0000\uFFFC\u0000\uFFFD"
                    if (isInstruct) {
                        val original = coreChat[j].mes
                        coreChat[j].mes = original.replace(formatToken, "") + formatToken
                        chat2[i] = formatHistoryItem(coreChat[j], FORCE_LAST)
                        coreChat[j].mes = original
                    }
                    chat2[i] = if (chat2[i].contains(formatToken)) {
                        chat2[i].substring(0, chat2[i].lastIndexOf(formatToken))
                    } else {
                        val idx = chat2[i].lastIndexOf(coreChat[j].mes)
                        chat2[i].substring(0, idx + coreChat[j].mes.length)
                    }
                }
                if (coreChat[j].isUser) userMessageIndices += i
                i--
                j++
            }
        }

        val instr = instruct
        val addUserAlignment = instr != null && instr.userAlignmentMessage.isNotEmpty()
        val userAlignmentMessage = if (addUserAlignment) {
            formatHistoryItem(Item(name1, true, sub(instr!!.userAlignmentMessage)), FORCE_FIRST)
        } else {
            ""
        }

        if (chat2.isEmpty()) chat2 += ""
        var examplesString = ""
        var chatString = addChatsSeparator("")
        var cyclePrompt = ""

        fun modifyLastPromptLine(last: String): String {
            var s = last
            if (isInstruct && !isContinue) s += formatInstructModePrompt(if (isImpersonate) name1 else name2)
            if (!isInstruct && isImpersonate && !isContinue) {
                if (!s.endsWith("\n")) s += "\n"
                s += "$name1:"
            }
            val continuingOnFirst = chat.size == 1 && isContinue
            if (!isInstruct && forceName2 && !continuingOnFirst) {
                if (!s.endsWith("\n")) s += "\n"
                if (!isContinue || chat.lastOrNull()?.role != MessageRole.User) s += "$name2:"
            }
            return s
        }

        fun messagesTokenCount() = countPadded(
            listOf(combinedStoryString, examplesString, userAlignmentMessage, chatString, modifyLastPromptLine(""), cyclePrompt)
                .joinToString("").replace("\r", ""),
        )

        if (isContinue && chat2.size > 1) {
            cyclePrompt = chat2.removeAt(0)
            injectedIndices = injectedIndices.map { it - 1 }.filter { it >= 0 }.toMutableList()
            userMessageIndices = ArrayList(userMessageIndices.map { it - 1 }.filter { it >= 0 })
        }

        var arrMes = arrayOfNulls<String>(chat2.size).toMutableList()
        var tokenCount = messagesTokenCount()
        var lastAddedIndex = 0
        for (index in injectedIndices) {
            val item = chat2.getOrNull(index) ?: continue
            tokenCount += tokens.count(item.replace("\r", ""))
            if (tokenCount < maxContext) {
                chatString += item
                arrMes[index] = item
                lastAddedIndex = maxOf(lastAddedIndex, index)
            } else {
                break
            }
        }
        for (i in chat2.indices) {
            if (arrMes[i] != null) continue
            val item = chat2[i]
            tokenCount += tokens.count(item.replace("\r", ""))
            if (tokenCount < maxContext) {
                chatString += item
                arrMes[i] = item
                lastAddedIndex = maxOf(lastAddedIndex, i)
            } else {
                break
            }
        }
        val stoppedAtUser = lastAddedIndex in userMessageIndices
        if (addUserAlignment && !stoppedAtUser) {
            tokenCount += tokens.count(userAlignmentMessage.replace("\r", ""))
            chatString = userAlignmentMessage + chatString
            arrMes.add(userAlignmentMessage)
            injectedIndices.add(arrMes.size - 1)
        }
        arrMes = arrMes.filterNotNull().toMutableList()

        tokenCount = messagesTokenCount()
        var countExmAdd = 0
        for (example in mesExamplesArray) {
            tokenCount += tokens.count(example.replace("\r", ""))
            examplesString += example
            if (tokenCount < maxContext) countExmAdd++ else break
        }

        val generatedPromptCache = cyclePrompt
        val mesSend = ArrayList<String>()
        arrMes.reverse()
        arrMes.forEachIndexed { i, raw ->
            var item = raw!!
            if (i == arrMes.size - 1 && !isContinue) {
                if (!isInstruct || instr!!.wrap) item = item.replaceFirst(Regex("\n?$"), "")
            }
            mesSend += item
        }

        var mesExmString = ""
        fun setPromptString() {
            mesExmString = mesExamplesArray.take(countExmAdd).joinToString("")
            if (mesSend.isNotEmpty()) mesSend[mesSend.size - 1] = modifyLastPromptLine(mesSend.last())
        }

        // `checkPromptSize` mutates `mesSend` through `setPromptString` on every pass, like ST.
        fun checkPromptSize() {
            while (true) {
                setPromptString()
                val prompt = listOf(
                    combinedStoryString,
                    mesExmString,
                    addChatsSeparator(mesSend.joinToString("")),
                    "\n",
                    modifyLastPromptLine(""),
                    generatedPromptCache,
                ).joinToString("").replace("\r", "")
                if (countPadded(prompt) <= maxContext) return
                when {
                    countExmAdd > 0 -> countExmAdd--
                    mesSend.isNotEmpty() -> mesSend.removeAt(0)
                    else -> return
                }
            }
        }
        if (generatedPromptCache.isNotEmpty()) checkPromptSize() else setPromptString()

        val mesSendString = addChatsSeparator(mesSend.joinToString(""))
        val finalPrompt = listOf(combinedStoryString, mesExmString, mesSendString, generatedPromptCache)
            .joinToString("").replace("\r", "")
        return BuiltPrompt.Text(finalPrompt, getStoppingStrings(), tokens.count(finalPrompt))
    }

    private fun addChatsSeparator(s: String) = if (ctx.chatStart.isNotEmpty()) sub(ctx.chatStart + "\n") + s else s

    /** `renderStoryString`. */
    fun renderStoryString(params: Map<String, String>): String {
        var output = StoryString.render(ctx.storyString, params) { name -> sub("{{$name}}") }
        output = sub(output, n1 = params["user"], n2 = params["char"])
        output = output.replaceFirst(Regex("^\n+"), "")
        if (output.isNotEmpty() && !output.endsWith("\n") && ctx.storyStringPosition != EXT_IN_CHAT) {
            val i = instruct
            if (i == null || (i.wrap && i.storyStringSuffix.isEmpty())) output += "\n"
        }
        return output
    }

    /** `doChatInject`: inserts in-chat extension prompts; returns indices of injected items (newest = 0). */
    private fun doChatInject(messages: MutableList<Item>, extra: List<ExtPrompt>): MutableList<Int> {
        val all = (extPrompts + extra).sortedBy { it.key }
        fun ext(depth: Int, role: Int): String {
            val v = all.filter { it.position == EXT_IN_CHAT && it.value.isNotEmpty() && it.depth == depth && it.role == role }
                .joinToString("\n") { it.value.jsTrim() }
            return if (v.isEmpty()) "" else sub(v)
        }
        val injected = ArrayList<Item>()
        var totalInserted = 0
        messages.reverse()
        val depths = all.filter { it.position == EXT_IN_CHAT }.map { it.depth }.distinct().sorted()
        for (i in depths) {
            val roleMessages = ArrayList<Item>()
            for (role in listOf(0, 1, 2)) {
                val prompt = ext(i, role).trimStart()
                if (prompt.isNotEmpty()) {
                    val name = when (role) { 1 -> name1; 2 -> name2; else -> "" }
                    roleMessages += Item(name, role == 1, prompt, isNarrator = role == 0, injected = true)
                }
            }
            if (roleMessages.isNotEmpty()) {
                val depth = if (isContinue && i == 0) 1 else i
                val idx = minOf(depth + totalInserted, messages.size)
                messages.addAll(idx, roleMessages)
                totalInserted += roleMessages.size
                injected += roleMessages
            }
        }
        val indices = injected.map { m -> messages.indexOfFirst { it === m } }.toMutableList()
        messages.reverse()
        return indices
    }

    // ================================================================== CHAT COMPLETION

    private inner class Msg(val role: String, val content: String, val identifier: String, name: String? = null) {
        var name: String? = name
            private set
        var tokens: Int = if (content.isNotEmpty()) this@Build.tokens.countMessage(role, content) else 0
            private set

        fun setName(n: String) {
            name = n
            tokens = this@Build.tokens.countMessage(role, content, n)
        }
    }

    private inner class Coll(val identifier: String) {
        val items = ArrayList<Any>() // Msg | Coll
        fun tokens(): Int = items.sumOf { if (it is Msg) it.tokens else (it as Coll).tokens() }
        fun flatten(): List<Msg> = items.flatMap { if (it is Msg) listOf(it) else (it as Coll).flatten() }
        fun has(id: String): Boolean = items.any { (it is Msg && it.identifier == id) || (it is Coll && (it.identifier == id || it.has(id))) }
    }

    private class BudgetExceeded : RuntimeException()

    private inner class Completion(context: Int, response: Int) {
        var budget = context - response
        val slots = ArrayList<Coll?>()

        fun add(c: Coll, position: Int? = null) {
            if (budget - c.tokens() < 0) throw BudgetExceeded()
            if (position != null && position != -1) {
                while (slots.size <= position) slots += null
                slots[position] = c
            } else {
                slots += c
            }
            budget -= c.tokens()
        }

        private fun find(identifier: String): Coll = slots.first { it?.identifier == identifier }!!

        fun insert(m: Msg, identifier: String, atStart: Boolean = false, index: Int? = null) {
            if (budget - m.tokens < 0) throw BudgetExceeded()
            if (m.content.isNotEmpty()) {
                val c = find(identifier)
                when {
                    index != null -> c.items.add(minOf(index, c.items.size), m)
                    atStart -> c.items.add(0, m)
                    else -> c.items.add(m)
                }
                budget -= m.tokens
            }
        }

        fun canAfford(m: Msg) = budget - m.tokens >= 0
        fun canAffordAll(ms: List<Msg>) = budget - ms.sumOf { it.tokens } >= 0
        fun reserve(n: Int) { budget -= n }
        fun free(n: Int) { budget += n }
        fun has(id: String) = slots.any { it != null && (it.identifier == id || it.has(id)) }
        fun chat(): List<Msg> = slots.filterNotNull().flatMap { it.flatten() }.filter { it.content.isNotEmpty() }
    }

    /** A prompt of the collection after `preparePrompt` (content macro-substituted). */
    private data class P(
        val identifier: String,
        val role: String,
        val content: String,
        val systemPrompt: Boolean,
        val injectionPosition: Int,
        val injectionDepth: Int,
        val injectionOrder: Int,
        val forbidOverrides: Boolean,
    )

    fun chatCompletion(): BuiltPrompt.Chat {
        val presetPrompts = preset.prompts.associateBy { it.identifier }
        val mainOverride = req.systemPrompt
        fun prepare(p: PresetPrompt, content: String = p.content) = P(
            p.identifier, p.role ?: "system", sub(content), p.systemPrompt,
            p.injectionPosition, p.injectionDepth, p.injectionOrder, p.forbidOverrides,
        )

        // getPromptCollection(type)
        val collection = ArrayList<P>()
        for (entry in preset.order) {
            val prompt = presetPrompts[entry.identifier] ?: continue
            val content = if (prompt.identifier == "main" && mainOverride != null) mainOverride else prompt.content
            val allowed = entry.enabled && (prompt.injectionTrigger.isEmpty() || typeName() in prompt.injectionTrigger)
            if (allowed) collection += prepare(prompt, content) else if (entry.identifier == "main") collection += prepare(prompt, "")
        }
        fun index(id: String) = collection.indexOfFirst { it.identifier == id }
        fun get(id: String) = collection.firstOrNull { it.identifier == id }

        // preparePromptsForChatCompletion
        val scenarioText = if (scenario.isNotEmpty() && preset.scenarioFormat.isNotEmpty()) sub(preset.scenarioFormat) else scenario
        val personalityText = if (personality.isNotEmpty() && preset.personalityFormat.isNotEmpty()) sub(preset.personalityFormat) else personality
        val impersonationPrompt = if (preset.impersonationPrompt.isNotEmpty()) sub(preset.impersonationPrompt) else ""
        fun formatWi(v: String) = if (v.isEmpty()) "" else if (preset.wiFormat.isBlank()) v else preset.wiFormat.replace("{0}", v)
        val systemPrompts = buildList {
            add(Triple("worldInfoBefore", "system", formatWi(req.worldInfoBefore)))
            add(Triple("worldInfoAfter", "system", formatWi(req.worldInfoAfter)))
            add(Triple("charDescription", "system", description))
            add(Triple("charPersonality", "system", personalityText))
            add(Triple("scenario", "system", scenarioText))
            add(Triple("impersonate", "system", impersonationPrompt))
            add(Triple("quietPrompt", "system", req.quietPrompt.let { if (it.isEmpty()) "" else sub(it) }))
            add(Triple("groupNudge", "system", sub(preset.groupNudgePrompt)))
            add(Triple("bias", "assistant", ""))
            if (req.persona.description.isNotEmpty() && req.persona.position == PersonaPosition.InPrompt) {
                add(Triple("personaDescription", "system", req.persona.description))
            }
        }
        for ((id, role, content) in systemPrompts) {
            val existing = get(id)
            val presetRole = presetPrompts[id]?.role
            val p = P(
                identifier = id,
                role = if (existing != null) (presetRole ?: role) else role,
                content = sub(content),
                systemPrompt = true,
                injectionPosition = existing?.injectionPosition ?: 0,
                injectionDepth = existing?.injectionDepth ?: 4,
                injectionOrder = existing?.injectionOrder ?: 100,
                forbidOverrides = false,
            )
            val idx = index(id)
            if (idx != -1) collection[idx] = p else collection += p
        }
        // Character overrides of main / post-history instructions.
        get("main")?.let { main ->
            val original = main.content
            if (cardSystem.isNotEmpty() && !main.forbidOverrides && preset.order.any { it.identifier == "main" && it.enabled }) {
                collection[index("main")] = main.copy(content = sub(cardSystem, original = original))
            }
        }
        get("jailbreak")?.let { jb ->
            val original = jb.content
            if (cardJailbreak.isNotEmpty() && !jb.forbidOverrides) {
                collection[index("jailbreak")] = jb.copy(content = sub(cardJailbreak, original = original))
            }
        }

        // Chat history as setOpenAIMessages() builds it (chronological here).
        val coreChat = coreChat()
        val cyclePrompt = if (isContinue && coreChat.isNotEmpty()) {
            coreChat.last().mes.let { if (!it.endsWith(" ")) it + preset.continuePostfix else it }
        } else {
            ""
        }
        val oaiMessages = coreChat.map { item ->
            var role = if (item.isUser) "user" else "assistant"
            if (item.isNarrator) role = "system"
            var content = item.mes
            if (preset.namesBehavior == 2 && !item.isNarrator) content = "${item.name}: $content"
            content = content.replace("\r", "")
            ChatItem(role, content, item.name)
        }
        val examples = parseMesExamples(mesExamples, false).map { block ->
            parseExampleIntoIndividual(block.replaceFirst(Regex("<START>", RegexOption.IGNORE_CASE), "{Example Dialogue:}").replace("\r", ""))
        }

        val completion = Completion(req.sampler.contextSize, req.sampler.maxTokens)
        try {
            populate(completion, collection, ::index, ::get, oaiMessages.toMutableList(), examples, cyclePrompt)
        } catch (_: BudgetExceeded) {
            // ST shows "Mandatory prompts exceed the context size" and sends what it has.
        }
        var result = completion.chat()
        if (preset.squashSystemMessages) result = squash(result)
        val messages = result.map { PromptMessage(Role.fromStName(it.role), it.content, it.name) }
        return BuiltPrompt.Chat(messages, result.sumOf { it.tokens } + 3)
    }

    private data class ChatItem(val role: String, val content: String, val name: String?, val injected: Boolean = false)

    private fun populate(
        cc: Completion,
        prompts: List<P>,
        index: (String) -> Int,
        get: (String) -> P?,
        messagesIn: MutableList<ChatItem>,
        examples: List<List<Triple<String, String, String>>>,
        cyclePrompt: String,
    ) {
        fun addTo(source: String) {
            val p = get(source) ?: return
            if (p.injectionPosition == 1) return
            val c = Coll(source)
            c.items += Msg(p.role, p.content, p.identifier)
            cc.add(c, index(source))
        }
        cc.reserve(3)
        for (id in listOf("worldInfoBefore", "main", "worldInfoAfter", "charDescription", "charPersonality", "scenario", "personaDescription")) addTo(id)

        val control = Coll("controlPrompts")
        if (isImpersonate) get("impersonate")?.let { control.items += Msg(it.role, it.content, it.identifier) }
        get("quietPrompt")?.takeIf { it.content.isNotEmpty() }?.let { control.items += Msg(it.role, it.content, it.identifier) }
        cc.reserve(control.tokens())

        val userRelative = prompts.filter { !it.systemPrompt && it.injectionPosition != 1 }.map { it.identifier }
        val absolute = prompts.filter { it.injectionPosition == 1 }
        for (id in listOf("nsfw", "jailbreak") + userRelative) addTo(id)
        if (get("enhanceDefinitions") != null) addTo("enhanceDefinitions")

        var messages = messagesIn
        if (isContinue && preset.continuePrefill && messages.isNotEmpty()) {
            val last = messages.removeAt(messages.size - 1)
            val prefill = if (last.role == "assistant" && req.family == ApiFamily.ChatCompletion && req.supportsAssistantPrefill) sub(preset.assistantPrefill) else ""
            val content = listOf(prefill, last.content).filter { it.isNotEmpty() }.joinToString("\n\n")
            val m = Msg(last.role, content, "continuePrefill")
            control.items += m
            cc.reserve(m.tokens)
        }

        messages = injectInChat(absolute, messages)

        // populateChatHistory
        if (get("chatHistory") != null) {
            cc.add(Coll("chatHistory"), index("chatHistory"))
            val newChat = Msg("system", sub(preset.newChatPrompt), "newMainChat")
            cc.reserve(newChat.tokens)
            var continueColl: Coll? = null
            if (isContinue && cyclePrompt.isNotEmpty() && !preset.continuePrefill) {
                continueColl = Coll("continueNudge")
                val idx = messages.indexOfLast { !it.injected }
                if (idx >= 0) {
                    val m = messages.removeAt(idx)
                    continueColl.items += Msg(m.role, sub(m.content), "continueMessage")
                }
                continueColl.items += Msg("system", sub(preset.continueNudgePrompt), "continueNudge")
                cc.reserve(continueColl.tokens())
            }
            val last = messages.lastOrNull()
            if (last != null && last.role == "assistant" && preset.sendIfEmpty.isNotEmpty()) {
                val m = Msg("user", preset.sendIfEmpty, "emptyUserMessageReplacement")
                if (cc.canAfford(m)) cc.insert(m, "chatHistory")
            }
            val pool = messages.reversed()
            for ((i, item) in pool.withIndex()) {
                val m = Msg(item.role, sub(item.content), "chatHistory-${messages.size - i}")
                if (preset.namesBehavior == 1 && item.name != null) m.setName(sanitizeName(item.name))
                if (cc.canAfford(m)) cc.insert(m, "chatHistory", atStart = true) else break
            }
            cc.free(newChat.tokens)
            cc.insert(newChat, "chatHistory", atStart = true)
            if (continueColl != null) {
                cc.free(continueColl.tokens())
                cc.add(continueColl, -1)
            }
        }

        // populateDialogueExamples
        if (get("dialogueExamples") != null) {
            cc.add(Coll("dialogueExamples"), index("dialogueExamples"))
            if (examples.isNotEmpty()) {
                val newExampleChat = Msg("system", sub(preset.newExampleChatPrompt), "newChat")
                for ((di, dialogue) in examples.withIndex()) {
                    val msgs = dialogue.mapIndexed { pi, (role, content, name) ->
                        Msg(role, content, "dialogueExamples $di-$pi").also { it.setName(name) }
                    }
                    if (!cc.canAffordAll(listOf(newExampleChat) + msgs)) break
                    cc.insert(newExampleChat, "dialogueExamples")
                    msgs.forEach { cc.insert(it, "dialogueExamples") }
                }
            }
        }

        cc.free(control.tokens())
        if (control.items.isNotEmpty()) cc.add(control)
    }

    /** `populationInjectionPrompts` (absolute prompts + in-chat extension prompts). */
    private fun injectInChat(absolute: List<P>, chronological: MutableList<ChatItem>): MutableList<ChatItem> {
        val messages = chronological.reversed().toMutableList()
        var totalInserted = 0
        val depths = (absolute.map { it.injectionDepth } + extPrompts.filter { it.position == EXT_IN_CHAT }.map { it.depth }).distinct().sorted()
        for (i in depths) {
            val depthPrompts = absolute.filter { it.injectionDepth == i && it.content.isNotEmpty() }
            val roleMessages = ArrayList<ChatItem>()
            val orders = (depthPrompts.map { it.injectionOrder } + 100).distinct().sortedDescending()
            for (order in orders) {
                val orderPrompts = depthPrompts.filter { it.injectionOrder == order }
                for ((roleIdx, role) in listOf("system", "user", "assistant").withIndex()) {
                    val rolePrompts = orderPrompts.filter { it.role == role }.joinToString("\n") { it.content }
                    val ext = if (order == 100) getExtensionPrompt(EXT_IN_CHAT, i, "\n", roleIdx, false) else ""
                    val joint = listOf(rolePrompts, ext).filter { it.isNotEmpty() }.joinToString("\n") { it.jsTrim() }
                    if (joint.isNotEmpty()) roleMessages += ChatItem(role, joint, null, injected = true)
                }
            }
            if (roleMessages.isNotEmpty()) {
                val idx = minOf(i + totalInserted, messages.size)
                messages.addAll(idx, roleMessages)
                totalInserted += roleMessages.size
            }
        }
        return messages.reversed().toMutableList()
    }

    private fun squash(list: List<Msg>): List<Msg> {
        val exclude = setOf("newMainChat", "newChat", "groupNudge")
        fun squashable(m: Msg) = m.identifier !in exclude && m.role == "system" && m.name == null
        val out = ArrayList<Msg>()
        for (m in list) {
            if (m.role == "system" && m.content.isEmpty()) continue
            val last = out.lastOrNull()
            if (squashable(m) && last != null && squashable(last)) {
                out[out.size - 1] = Msg("system", last.content + "\n" + m.content, last.identifier)
            } else {
                out += m
            }
        }
        return out
    }

    private fun sanitizeName(name: String) = name.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64)

    // ================================================================== cleanUpMessage

    fun cleanUpMessage(raw: String): String {
        var s = raw
        for (stop in getStoppingStrings()) {
            if (stop.isEmpty()) continue
            val at = s.indexOf(stop)
            if (at >= 0) {
                s = s.substring(0, at)
                continue
            }
            for (j in stop.length downTo 1) {
                if (s.endsWith(stop.substring(0, j))) {
                    s = s.dropLast(j)
                    break
                }
            }
        }
        s = s.replace(Regex("[^\\S\\r\\n]+$", RegexOption.MULTILINE), "")
        val wrongName = if (isImpersonate) name2 else name1
        if (wrongName.isNotEmpty()) {
            if (s.indexOf("$wrongName:") == 0) s = ""
            val idx = s.indexOf("\n$wrongName:")
            if (idx >= 0) s = s.substring(0, idx)
        }
        s.indexOf("<|endoftext|>").takeIf { it >= 0 }?.let { s = s.substring(0, it) }
        val i = instruct
        if (i != null && i.stopSequence.isNotEmpty()) s.indexOf(i.stopSequence).takeIf { it >= 0 }?.let { s = s.substring(0, it) }
        if (i != null && i.inputSequence.isNotBlank()) s.indexOf(i.inputSequence).takeIf { it >= 0 }?.let { s = s.substring(0, it) }
        if (i != null && i.sequencesAsStopStrings) {
            val seqs = listOf(
                i.inputSequence to (isImpersonate && i.inputSequence.isNotBlank()),
                i.outputSequence to (!isImpersonate && i.outputSequence.isNotBlank()),
                i.lastOutputSequence to (!isImpersonate && i.lastOutputSequence.isNotBlank()),
            )
            for ((value, apply) in seqs) {
                if (!apply) continue
                value.split("\n").filter { it.isNotBlank() }.forEach { line -> s = s.replace(line, "") }
            }
        }
        s = s.replace(Regex("(^|\n)${Regex.escape(name2)}:\\s*"), "$1")
        if (isImpersonate) s = s.jsTrim()
        s = fixMarkdown(s)
        val nameToTrim = if (isImpersonate) name1 else name2
        if (nameToTrim.isNotEmpty() && s.startsWith("$nameToTrim:")) s = s.replaceFirst("$nameToTrim:", "").trimStart()
        if (isImpersonate) s = s.jsTrim()
        if (ctx.trimSentences && !isChat) s = trimToEndSentence(s)
        return s.jsTrim()
    }

    /** `fixMarkdown(text, forDisplay = false)`: removes spaces just inside `*`/`_` pairs. */
    private fun fixMarkdown(text: String): String {
        val format = Regex("([*_]{1,2})([\\s\\S]*?)\\1")
        val ws = "[\\t \\u00a0\\u1680\\u2000-\\u200a\\u202f\\u205f\\u3000\\ufeff]+"
        val inner = Regex("(\\*|_)($ws)|($ws)(\\*|_)")
        var out = text
        for (m in format.findAll(text).toList().asReversed()) {
            val replaced = inner.replace(m.value) { it.groupValues[1] + it.groupValues[4] }
            out = out.substring(0, m.range.first) + replaced + out.substring(m.range.last + 1)
        }
        return out
    }

    /** `trimToEndSentence` from `public/scripts/utils.js`. */
    private fun trimToEndSentence(input: String): String {
        if (input.isEmpty()) return ""
        val punctuation = setOf('.', '!', '?', '*', '"', ')', '}', '`', ']', '$', '。', '！', '？', '”', '）', '】', '’', '」', '_')
        var last = -1
        val chars = input.codePoints().toArray()
        for (i in chars.indices.reversed()) {
            val c = chars[i]
            if (c < 0x10000 && c.toChar() in punctuation) {
                last = i
                break
            }
            if (Character.getType(c) == Character.OTHER_SYMBOL.toInt() || Character.getType(c) == Character.SURROGATE.toInt() || c >= 0x1F000) {
                last = i
                break
            }
        }
        if (last == -1) return input.trimEnd()
        val sb = StringBuilder()
        for (i in 0..last) sb.appendCodePoint(chars[i])
        return sb.toString().trimEnd()
    }

    companion object {
        const val FORCE_FIRST = 1
        const val FORCE_LAST = 2
        const val TOKEN_PADDING = 64
        val NAME_RE = Regex("\\{\\{name\\}\\}", RegexOption.IGNORE_CASE)
    }
}

private fun String.jsTrim(): String = trim { it.isWhitespace() || it == '\uFEFF' }

@Suppress("unused")
private fun MacroVariables.isEmpty() = snapshot().isEmpty()
