package com.aegisplus.starry.core.prompt.macro

import java.time.Duration
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.random.Random

/**
 * Registers the built-in macros of SillyTavern 1.19.1
 * (`public/scripts/macros/definitions/`): core, env, chat, time, instruct, state, variable.
 * Macros that depend on the browser (`isMobile`, `firstDisplayedMessageId`, `hasExtension`)
 * return the value a fresh ST install on a phone would.
 */
internal object MacroDefinitions {
    private val S = listOf(MacroArgType.STRING)
    private val SN = listOf(MacroArgType.STRING, MacroArgType.NUMBER)
    private val I = listOf(MacroArgType.INTEGER)

    fun registerAll(r: MacroRegistry) {
        registerCore(r)
        registerEnv(r)
        registerChat(r)
        registerTime(r)
        registerInstruct(r)
        registerState(r)
        registerVariables(r)
    }

    private fun simple(name: String, vararg aliases: String, handler: (MacroExecutionContext) -> String) =
        MacroDefinition(name, aliases.toList(), handler = handler)

    // ------------------------------------------------------------------ core

    private fun registerCore(r: MacroRegistry) {
        r.register(MacroDefinition("space", argTypes = listOf(I), minArgs = 0) { " ".repeat(it.arg(0)?.trim()?.toIntOrNull() ?: 1) })
        r.register(MacroDefinition("newline", argTypes = listOf(I), minArgs = 0) { "\n".repeat(it.arg(0)?.trim()?.toIntOrNull() ?: 1) })
        r.register(simple("noop") { "" })
        r.register(MacroDefinition("trim", argTypes = listOf(S), minArgs = 0) { if (it.isScoped) it.arg(0).orEmpty() else "{{trim}}" })
        r.register(
            MacroDefinition("if", argTypes = listOf(S, S), delayArgResolution = true) { ctx ->
                val rawCondition = ctx.arg(0).orEmpty()
                val rawContent = ctx.arg(1).orEmpty()
                var inverted = false
                var condition = rawCondition
                if (Regex("^\\s*!").containsMatchIn(rawCondition)) {
                    inverted = true
                    condition = rawCondition.replaceFirst(Regex("^\\s*!\\s*"), "")
                }
                condition = ctx.resolve(condition)
                val shorthand = Regex("^([.$])([a-zA-Z](?:[\\w-]*[\\w])?)$").find(condition)
                if (shorthand != null) {
                    val (prefix, varName) = shorthand.destructured
                    condition = ctx.resolve("{{${if (prefix == ".") "getvar" else "getglobalvar"}::$varName}}")
                } else {
                    val def = r.getPrimary(condition)
                    if (def != null && def.minArgs == 0) condition = ctx.resolve("{{$condition}}")
                }
                var falsy = condition == "" || isFalseBoolean(condition)
                if (inverted) falsy = !falsy
                val (thenBranch, elseBranch) = MacroEngine(r).splitOnTopLevelElse(rawContent)
                val chosen = if (!falsy) thenBranch else elseBranch ?: return@MacroDefinition ""
                val result = ctx.resolve(chosen)
                if (ctx.flags.preserveWhitespace) result else ctx.trimContent(result)
            },
        )
        r.register(simple("else") { MacroEngine.ELSE_MARKER })
        r.register(simple("input") { it.env.state.input })
        r.register(simple("maxPrompt", "maxPromptTokens") { (it.env.state.maxContext - it.env.state.maxResponse).toString() })
        r.register(simple("maxContext", "maxContextTokens") { it.env.state.maxContext.toString() })
        r.register(simple("maxResponse", "maxResponseTokens") { it.env.state.maxResponse.toString() })
        r.register(MacroDefinition("reverse", argTypes = listOf(S)) { ctx -> ctx.arg(0).orEmpty().codePoints().toArray().reversed().joinToString("") { String(Character.toChars(it)) } })
        r.register(MacroDefinition("//", listOf("comment"), argTypes = listOf(S), minArgs = 0, strictArgs = false) { "" })
        r.register(
            MacroDefinition("roll", argTypes = listOf(S)) { ctx ->
                var formula = ctx.arg(0).orEmpty().trim()
                if (Regex("^\\d+$").matches(formula)) formula = "1d$formula"
                Dice.roll(formula, ctx.env.state.random)?.toString() ?: ""
            },
        )
        r.register(
            MacroDefinition("random", list = MacroListSpec()) { ctx ->
                var list = ctx.list.orEmpty()
                if (list.size == 1) list = readSingleArgsRandomList(list[0])
                if (list.isEmpty()) "" else list[(ctx.env.state.random.nextDouble() * list.size).toInt()]
            },
        )
        r.register(
            MacroDefinition("pick", list = MacroListSpec()) { ctx ->
                var list = ctx.list.orEmpty()
                if (list.size == 1) list = readSingleArgsRandomList(list[0])
                if (list.isEmpty()) return@MacroDefinition ""
                val state = ctx.env.state
                val chatIdHash = StHash.getStringHash(state.chatId)
                val parts = listOfNotNull(chatIdHash.toString(), ctx.env.contentHash.toString(), ctx.globalOffset.toString(), state.pickRerollSeed)
                val seed = StHash.getStringHash(parts.joinToString("-"))
                val rng = SeedRandom(seed.toString())
                list[(rng.nextDouble() * list.size).toInt()]
            },
        )
        r.register(
            MacroDefinition("banned", argTypes = listOf(S)) { ctx ->
                val word = ctx.arg(0).orEmpty().replace(Regex("^\"|\"$"), "")
                if (ctx.env.state.mainApi == "textgenerationwebui") ctx.env.state.bannedWords += word
                ""
            },
        )
        r.register(MacroDefinition("outlet", argTypes = listOf(S)) { ctx -> ctx.arg(0)?.let { ctx.env.state.outlets[it] }.orEmpty() })
    }

    private fun readSingleArgsRandomList(s: String): List<String> =
        if (s.contains("::")) {
            s.split("::").map { it.jsTrim() }
        } else {
            s.replace("\\,", "##\uFFFDCOMMA\uFFFD##").split(",").map { it.jsTrim().replace("##\uFFFDCOMMA\uFFFD##", ",") }
        }

    // ------------------------------------------------------------------ env

    private fun registerEnv(r: MacroRegistry) {
        r.register(simple("user") { it.env.names.user })
        r.register(simple("char") { it.env.names.char })
        r.register(simple("group", "charIfNotGroup") { it.env.names.group })
        r.register(simple("groupNotMuted") { it.env.names.groupNotMuted })
        r.register(simple("notChar") { it.env.names.notChar })
        r.register(simple("charPrompt") { it.env.character?.charPrompt.orEmpty() })
        r.register(simple("charInstruction", "charJailbreak") { it.env.character?.charInstruction.orEmpty() })
        r.register(simple("charDescription", "description") { it.env.character?.description.orEmpty() })
        r.register(simple("charPersonality", "personality") { it.env.character?.personality.orEmpty() })
        r.register(simple("charScenario", "scenario") { it.env.character?.scenario.orEmpty() })
        r.register(simple("persona") { it.env.character?.persona.orEmpty() })
        r.register(simple("mesExamplesRaw") { it.env.character?.mesExamplesRaw.orEmpty() })
        r.register(
            simple("mesExamples") { ctx ->
                val raw = ctx.env.character?.mesExamplesRaw.orEmpty()
                if (raw.isEmpty()) "" else ctx.env.state.formatMesExamples(raw, ctx.env.names.user, ctx.env.names.char)
            },
        )
        r.register(simple("charDepthPrompt") { it.env.character?.charDepthPrompt.orEmpty() })
        r.register(simple("charCreatorNotes", "creatorNotes") { it.env.character?.creatorNotes.orEmpty() })
        r.register(
            MacroDefinition("charFirstMessage", listOf("greeting"), argTypes = listOf(I), minArgs = 0) { ctx ->
                val i = ctx.arg(0)?.trim()?.toIntOrNull() ?: 0
                val c = ctx.env.character ?: return@MacroDefinition ""
                if (i == 0) c.firstMessage else c.alternateGreetings.getOrNull(i - 1).orEmpty()
            },
        )
        r.register(simple("charVersion", "version", "char_version") { it.env.character?.version.orEmpty() })
        r.register(simple("model") { it.env.model })
        r.register(simple("original") { ctx -> ctx.env.original?.invoke() ?: throw MacroEngine.OriginalMissing() })
        r.register(simple("isMobile") { "true" })
    }

    // ------------------------------------------------------------------ chat

    private fun lastMessageId(chat: List<MacroChatMessage>, excludeSwipeInProgress: Boolean = true, filter: ((MacroChatMessage) -> Boolean)? = null): Int? {
        for (i in chat.indices.reversed()) {
            val m = chat[i]
            if (excludeSwipeInProgress && m.swipeId >= m.swipeCount) continue
            if (filter == null || filter(m)) return i
        }
        return null
    }

    private fun registerChat(r: MacroRegistry) {
        r.register(simple("lastMessage") { ctx -> lastMessageId(ctx.env.state.chat)?.let { ctx.env.state.chat[it].mes }.orEmpty() })
        r.register(simple("lastMessageId") { ctx -> lastMessageId(ctx.env.state.chat)?.toString().orEmpty() })
        r.register(simple("lastUserMessage") { ctx -> lastMessageId(ctx.env.state.chat) { it.isUser && !it.isSystem }?.let { ctx.env.state.chat[it].mes }.orEmpty() })
        r.register(simple("lastCharMessage") { ctx -> lastMessageId(ctx.env.state.chat) { !it.isUser && !it.isSystem }?.let { ctx.env.state.chat[it].mes }.orEmpty() })
        r.register(simple("firstIncludedMessageId") { it.env.state.firstIncludedMessageId?.toString().orEmpty() })
        r.register(simple("firstDisplayedMessageId") { if (it.env.state.chat.isEmpty()) "" else "0" })
        r.register(simple("lastSwipeId") { ctx -> lastMessageId(ctx.env.state.chat, false)?.let { ctx.env.state.chat[it].swipeCount.toString() }.orEmpty() })
        r.register(simple("currentSwipeId") { ctx -> lastMessageId(ctx.env.state.chat, false)?.let { (ctx.env.state.chat[it].swipeId + 1).toString() }.orEmpty() })
        r.register(simple("allChatRange") { ctx -> ctx.env.state.chat.let { if (it.isEmpty()) "" else "0-${it.size - 1}" } })
    }

    // ------------------------------------------------------------------ time

    private fun registerTime(r: MacroRegistry) {
        r.register(
            MacroDefinition("time", argTypes = listOf(S), minArgs = 0) { ctx ->
                val now = ctx.env.state.now
                val spec = ctx.arg(0)
                val match = spec?.let { Regex("^UTC([+-]\\d+)$").find(it) }
                val offset = match?.groupValues?.get(1)?.toIntOrNull()
                // moment's utcOffset(n) treats |n| < 16 as hours.
                val time = if (offset == null) now else now.withZoneSameInstant(ZoneOffset.ofTotalSeconds(if (offset in -15..15) offset * 3600 else offset * 60))
                MomentFormat.format(time, "LT")
            },
        )
        r.register(simple("date") { MomentFormat.format(it.env.state.now, "LL") })
        r.register(simple("weekday") { MomentFormat.format(it.env.state.now, "dddd") })
        r.register(simple("isotime") { MomentFormat.format(it.env.state.now, "HH:mm") })
        r.register(simple("isodate") { MomentFormat.format(it.env.state.now, "YYYY-MM-DD") })
        r.register(MacroDefinition("datetimeformat", argTypes = listOf(S)) { MomentFormat.format(it.env.state.now, it.arg(0).orEmpty()) })
        r.register(
            simple("idleDuration", "idle_duration") { ctx ->
                val chat = ctx.env.state.chat
                var last: MacroChatMessage? = null
                var takeNext = false
                for (m in chat.asReversed()) {
                    if (m.isSystem) continue
                    if (m.isUser && takeNext) {
                        last = m
                        break
                    }
                    takeNext = true
                }
                val date = last?.sendDate ?: return@simple "just now"
                MomentFormat.humanize(Duration.between(date, ctx.env.state.now.toInstant()))
            },
        )
        r.register(
            MacroDefinition("timeDiff", argTypes = listOf(S, S)) { ctx ->
                val left = MomentFormat.parseLoose(ctx.arg(0).orEmpty(), ctx.env.state.now.zone)
                val right = MomentFormat.parseLoose(ctx.arg(1).orEmpty(), ctx.env.state.now.zone)
                if (left == null || right == null) "Invalid date" else MomentFormat.humanize(Duration.between(right, left), withSuffix = true)
            },
        )
    }

    // ------------------------------------------------------------------ instruct

    private fun registerInstruct(r: MacroRegistry) {
        fun reg(names: List<String>, enabled: (MacroInstructValues) -> Boolean, value: (MacroInstructValues) -> String) {
            r.register(MacroDefinition(names.first(), names.drop(1)) { ctx -> ctx.env.state.instruct.let { if (enabled(it)) value(it) else "" } })
        }
        val inst = { v: MacroInstructValues -> v.instructEnabled }
        reg(listOf("instructStoryStringPrefix"), inst) { it.storyStringPrefix }
        reg(listOf("instructStoryStringSuffix"), inst) { it.storyStringSuffix }
        reg(listOf("instructUserPrefix", "instructInput"), inst) { it.inputSequence }
        reg(listOf("instructUserSuffix"), inst) { it.inputSuffix }
        reg(listOf("instructAssistantPrefix", "instructOutput"), inst) { it.outputSequence }
        reg(listOf("instructAssistantSuffix", "instructSeparator"), inst) { it.outputSuffix }
        reg(listOf("instructSystemPrefix"), inst) { it.systemSequence }
        reg(listOf("instructSystemSuffix"), inst) { it.systemSuffix }
        reg(listOf("instructFirstAssistantPrefix", "instructFirstOutputPrefix"), inst) { it.firstOutputSequence.ifEmpty { it.outputSequence } }
        reg(listOf("instructLastAssistantPrefix", "instructLastOutputPrefix"), inst) { it.lastOutputSequence.ifEmpty { it.outputSequence } }
        reg(listOf("instructStop"), inst) { it.stopSequence }
        reg(listOf("instructUserFiller"), inst) { it.userAlignmentMessage }
        reg(listOf("instructSystemInstructionPrefix"), inst) { it.lastSystemSequence }
        reg(listOf("instructFirstUserPrefix", "instructFirstInput"), inst) { it.firstInputSequence.ifEmpty { it.inputSequence } }
        reg(listOf("instructLastUserPrefix", "instructLastInput"), inst) { it.lastInputSequence.ifEmpty { it.inputSequence } }
        reg(listOf("defaultSystemPrompt", "instructSystem", "instructSystemPrompt"), { it.syspromptEnabled }) { it.syspromptContent }
        r.register(
            simple("systemPrompt") { ctx ->
                val v = ctx.env.state.instruct
                if (!v.syspromptEnabled) return@simple ""
                val charPrompt = ctx.env.character?.charPrompt.orEmpty()
                if (v.preferCharacterPrompt && charPrompt.isNotEmpty()) charPrompt else v.syspromptContent
            },
        )
        reg(listOf("exampleSeparator", "chatSeparator"), { true }) { it.exampleSeparator }
        reg(listOf("chatStart"), { true }) { it.chatStart }
    }

    // ------------------------------------------------------------------ state

    private fun registerState(r: MacroRegistry) {
        r.register(simple("lastGenerationType") { it.env.state.lastGenerationType })
        r.register(MacroDefinition("hasExtension", argTypes = listOf(S)) { "false" })
    }

    // ------------------------------------------------------------------ variables

    private fun registerVariables(r: MacroRegistry) {
        for (global in listOf(false, true)) {
            val p = if (global) "global" else ""
            fun vars(ctx: MacroExecutionContext) = if (global) ctx.env.state.globalVariables else ctx.env.state.localVariables
            r.register(MacroDefinition("set${p}var", argTypes = listOf(S, SN)) { vars(it).set(it.arg(0)!!, it.arg(1)!!); "" })
            r.register(MacroDefinition("add${p}var", argTypes = listOf(S, SN)) { vars(it).add(it.arg(0)!!, it.arg(1)!!); "" })
            r.register(MacroDefinition("inc${p}var", argTypes = listOf(S)) { MacroVariables.stringify(vars(it).inc(it.arg(0)!!)) })
            r.register(MacroDefinition("dec${p}var", argTypes = listOf(S)) { MacroVariables.stringify(vars(it).dec(it.arg(0)!!)) })
            r.register(MacroDefinition("get${p}var", argTypes = listOf(S)) { MacroVariables.stringify(vars(it).get(it.arg(0)!!)) })
            r.register(MacroDefinition("has${p}var", argTypes = listOf(S)) { vars(it).has(it.arg(0)!!).toString() })
            r.register(MacroDefinition("delete${p}var", argTypes = listOf(S)) { vars(it).del(it.arg(0)!!); "" })
            r.register(MacroDefinition("set${p}varkey", argTypes = listOf(S, S, SN)) { vars(it).set(it.arg(0)!!, it.arg(2)!!, index = it.arg(1)); "" })
            r.register(MacroDefinition("get${p}varkey", argTypes = listOf(S, S)) { MacroVariables.stringify(vars(it).get(it.arg(0)!!, index = it.arg(1))) })
        }
    }
}

/** Minimal port of `droll` (`XdY`, `XdY+Z`, `XdY-Z`). */
internal object Dice {
    private val FORMULA = Regex("^(\\d*)d(\\d+)(?:([+-])(\\d+))?$", RegexOption.IGNORE_CASE)

    fun roll(formula: String, random: Random): Int? {
        val m = FORMULA.matchEntire(formula.replace(" ", "")) ?: return null
        val count = m.groupValues[1].ifEmpty { "1" }.toInt()
        val sides = m.groupValues[2].toInt()
        if (count <= 0 || sides <= 0) return null
        var total = (1..count).sumOf { random.nextInt(1, sides + 1) }
        val mod = m.groupValues[4].toIntOrNull() ?: 0
        total += if (m.groupValues[3] == "-") -mod else mod
        return total
    }
}

/** Formats dates like moment.js with the default `en` locale. */
internal object MomentFormat {
    private val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
    private val DAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
    private val TOKENS = Regex(
        "\\[[^\\]]*\\]|LTS|LT|LLLL|LLL|LL|L|llll|lll|ll|l|MMMM|MMM|MM|Mo|M|DDDD|DDD|Do|DD|D|dddd|ddd|dd|do|d|E|e|YYYYYY|YYYY|YY|Y|gggg|gg|GGGG|GG|ww|w|WW|W|Qo|Q|A|a|HH|H|hh|h|kk|k|mm|m|ss|s|SSS|SS|S|ZZ|Z|X|x",
    )

    private fun ordinal(n: Int): String {
        val b = n % 10
        val suffix = if ((n % 100) / 10 == 1) "th" else when (b) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
        return "$n$suffix"
    }

    private val LONG = mapOf(
        "LTS" to "h:mm:ss A", "LT" to "h:mm A", "L" to "MM/DD/YYYY", "LL" to "MMMM D, YYYY",
        "LLL" to "MMMM D, YYYY h:mm A", "LLLL" to "dddd, MMMM D, YYYY h:mm A",
        "l" to "M/D/YYYY", "ll" to "MMM D, YYYY", "lll" to "MMM D, YYYY h:mm A", "llll" to "ddd, MMM D, YYYY h:mm A",
    )

    fun format(t: ZonedDateTime, pattern: String): String = TOKENS.replace(pattern) { m ->
        val tok = m.value
        if (tok.startsWith("[")) return@replace tok.substring(1, tok.length - 1)
        LONG[tok]?.let { return@replace format(t, it) }
        val h12 = (t.hour % 12).let { if (it == 0) 12 else it }
        val dow = t.dayOfWeek.value % 7 // 0 = Sunday
        val offset = t.offset.totalSeconds / 60
        val sign = if (offset < 0) "-" else "+"
        val oh = "%02d".format(kotlin.math.abs(offset) / 60)
        val om = "%02d".format(kotlin.math.abs(offset) % 60)
        when (tok) {
            "MMMM" -> MONTHS[t.monthValue - 1]
            "MMM" -> MONTHS[t.monthValue - 1].take(3)
            "MM" -> "%02d".format(t.monthValue)
            "Mo" -> ordinal(t.monthValue)
            "M" -> t.monthValue.toString()
            "DDDD" -> "%03d".format(t.dayOfYear)
            "DDD" -> t.dayOfYear.toString()
            "Do" -> ordinal(t.dayOfMonth)
            "DD" -> "%02d".format(t.dayOfMonth)
            "D" -> t.dayOfMonth.toString()
            "dddd" -> DAYS[t.dayOfWeek.value - 1]
            "ddd" -> DAYS[t.dayOfWeek.value - 1].take(3)
            "dd" -> DAYS[t.dayOfWeek.value - 1].take(2)
            "do" -> ordinal(dow)
            "d", "e" -> dow.toString()
            "E" -> t.dayOfWeek.value.toString()
            "YYYYYY" -> (if (t.year < 0) "-" else "+") + "%06d".format(kotlin.math.abs(t.year))
            "YYYY", "gggg", "GGGG" -> "%04d".format(t.year)
            "YY", "gg", "GG" -> "%02d".format(t.year % 100)
            "Y" -> t.year.toString()
            "Q" -> ((t.monthValue - 1) / 3 + 1).toString()
            "Qo" -> ordinal((t.monthValue - 1) / 3 + 1)
            "A" -> if (t.hour < 12) "AM" else "PM"
            "a" -> if (t.hour < 12) "am" else "pm"
            "HH" -> "%02d".format(t.hour)
            "H" -> t.hour.toString()
            "hh" -> "%02d".format(h12)
            "h" -> h12.toString()
            "kk" -> "%02d".format(if (t.hour == 0) 24 else t.hour)
            "k" -> (if (t.hour == 0) 24 else t.hour).toString()
            "mm" -> "%02d".format(t.minute)
            "m" -> t.minute.toString()
            "ss" -> "%02d".format(t.second)
            "s" -> t.second.toString()
            "SSS" -> "%03d".format(t.nano / 1_000_000)
            "SS" -> "%02d".format(t.nano / 10_000_000)
            "S" -> (t.nano / 100_000_000).toString()
            "ZZ" -> "$sign$oh$om"
            "Z" -> "$sign$oh:$om"
            "X" -> t.toEpochSecond().toString()
            "x" -> t.toInstant().toEpochMilli().toString()
            "w", "ww", "W", "WW" -> {
                val wk = t.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)
                if (tok.length == 2) "%02d".format(wk) else wk.toString()
            }
            else -> tok
        }
    }

    /** moment's `duration.humanize(withSuffix)` with default thresholds, `en` locale. */
    fun humanize(d: Duration, withSuffix: Boolean = false): String {
        val future = !d.isNegative
        val ms = kotlin.math.abs(d.toMillis()).toDouble()
        val seconds = Math.round(ms / 1000)
        val minutes = Math.round(ms / 60_000)
        val hours = Math.round(ms / 3_600_000)
        val days = Math.round(ms / 86_400_000)
        val months = Math.round(ms / (86_400_000 * 30.436875))
        val years = Math.round(ms / (86_400_000 * 365.25))
        val text = when {
            seconds < 45 -> "a few seconds"
            minutes <= 1 -> "a minute"
            minutes < 45 -> "$minutes minutes"
            hours <= 1 -> "an hour"
            hours < 22 -> "$hours hours"
            days <= 1 -> "a day"
            days < 26 -> "$days days"
            months <= 1 -> "a month"
            months < 11 -> "$months months"
            years <= 1 -> "a year"
            else -> "$years years"
        }
        if (!withSuffix) return text
        return if (future) "in $text" else "$text ago"
    }

    /** Parses ISO-ish date strings the way `moment(str)` accepts the common cases. */
    fun parseLoose(s: String, zone: java.time.ZoneId): java.time.Instant? {
        val str = s.trim()
        runCatching { return java.time.OffsetDateTime.parse(str).toInstant() }
        runCatching { return java.time.Instant.parse(str) }
        val m = Regex("^(\\d{4})-(\\d{2})-(\\d{2})(?:[ T](\\d{2}):(\\d{2})(?::(\\d{2}))?)?$").matchEntire(str) ?: return null
        val g = m.groupValues
        return runCatching {
            java.time.LocalDateTime.of(g[1].toInt(), g[2].toInt(), g[3].toInt(), g[4].ifEmpty { "0" }.toInt(), g[5].ifEmpty { "0" }.toInt(), g[6].ifEmpty { "0" }.toInt())
                .atZone(zone).toInstant()
        }.getOrNull()
    }
}
