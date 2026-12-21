package com.aegisplus.starry.core.prompt.macro

/**
 * Port of SillyTavern 1.19.1's macro engine (`MacroEngine.js` + `MacroCstWalker.js`), the
 * default engine since `experimental_macro_engine` became `true`.
 *
 * Pipeline: pre-processors (legacy `{{time_UTC±N}}`, `<USER>`/`<BOT>`/`<CHAR>` markers) →
 * lexer/parser → walker (scoped `{{x}}…{{/x}}` pairs, nested macros resolved inside-out,
 * unknown macros kept as text) → post-processors (`\{` unescape, legacy `{{trim}}`, else marker).
 */
internal class MacroEngine(val registry: MacroRegistry) {

    fun evaluate(input: String, env: MacroEnv, contextOffset: Int = 0): String {
        if (input.isEmpty()) return ""
        val pre = preProcess(input)
        val doc = MacroParser.parseDocument(pre)
        val evaluated = try {
            evaluateElements(pre, doc.elements, Context(pre, contextOffset, env))
        } catch (e: StackOverflowError) {
            return input
        } catch (e: Exception) {
            return input
        }
        return postProcess(evaluated)
    }

    private class Context(val text: String, val contextOffset: Int, val env: MacroEnv)

    private class Item(
        val startOffset: Int,
        val endOffset: Int,
        val node: MacroNode?,
    ) {
        var keepRaw = false
        var scoped: Scoped? = null
    }

    private class Scoped(val startOffset: Int, val endOffset: Int, val closingEndOffset: Int)

    private fun collectItems(elements: List<CstElement>): MutableList<Item> {
        val items = ArrayList<Item>()
        fun flatten(node: MacroNode) {
            for (child in node.children) {
                when (child) {
                    is TokenElement -> items += Item(child.startOffset, child.endOffset, null)
                    is MacroNode -> if (child.complete) items += Item(child.startOffset, child.endOffset, child) else flatten(child)
                }
            }
        }
        for (el in elements) {
            when (el) {
                is TokenElement -> items += Item(el.startOffset, el.endOffset, null)
                is MacroNode -> if (el.complete) items += Item(el.startOffset, el.endOffset, el) else flatten(el)
            }
        }
        items.sortWith(compareBy<Item> { it.startOffset }.thenBy { it.endOffset })
        return items
    }

    private fun evaluateElements(text: String, elements: List<CstElement>, ctx: Context): String {
        var items: List<Item> = collectItems(elements)
        items = processScopedMacros(items)
        if (items.isEmpty()) return text
        val sb = StringBuilder()
        var cursor = 0
        for (item in items) {
            if (item.startOffset > cursor) sb.append(text, cursor, item.startOffset)
            val node = item.node
            if (node == null || item.keepRaw) {
                sb.append(text, item.startOffset, item.endOffset + 1)
                cursor = item.endOffset + 1
            } else {
                sb.append(evaluateMacroNode(node, ctx, item.scoped))
                val scoped = item.scoped
                cursor = if (scoped != null && scoped.closingEndOffset > item.endOffset) scoped.closingEndOffset + 1 else item.endOffset + 1
            }
        }
        if (cursor < text.length) sb.append(text, cursor, text.length)
        return sb.toString()
    }

    private fun evaluateRawContent(raw: String, newContextOffset: Int, ctx: Context): String {
        if (raw.isEmpty()) return ""
        val doc = MacroParser.parseDocument(raw)
        return evaluateElements(raw, doc.elements, Context(raw, newContextOffset, ctx.env))
    }

    private fun evaluateMacroNode(node: MacroNode, ctx: Context, scoped: Scoped?): String {
        val text = ctx.text
        node.variable?.let { return evaluateVariableExpr(it, ctx) }

        val name = node.name
        val flags = if (node.flags.isEmpty()) MacroFlags.EMPTY else MacroFlags.parse(node.flags.map { it.image })
        val innerStart = node.start.end + 1
        val innerEnd = node.end!!.start - 1

        val def = registry.get(name)
        val delay = def?.delayArgResolution == true

        val args = ArrayList<String>()
        val evaluated = ArrayList<Triple<String, Int, Int>>()
        for (arg in node.arguments.orEmpty()) {
            val loc = arg.location
            val rawArg = if (loc != null) text.substring(loc.first, loc.last + 1) else ""
            val value = if (delay) rawArg else if (loc == null) "" else evaluateRawContent(rawArg, ctx.contextOffset + loc.first, ctx)
            args += value
            if (loc != null) evaluated += Triple(value, loc.first, loc.last)
        }
        if (scoped != null) {
            if (scoped.startOffset > scoped.endOffset) {
                args += ""
            } else {
                val rawScoped = text.substring(scoped.startOffset, scoped.endOffset + 1)
                var value = if (delay) {
                    rawScoped
                } else {
                    evaluateRawContent(rawScoped, ctx.contextOffset + scoped.startOffset, ctx)
                        .let { if (!flags.preserveWhitespace) trimScopedContent(it) else it }
                }
                args += value
                evaluated += Triple(value, scoped.startOffset, scoped.endOffset)
            }
        }
        evaluated.sortBy { it.second }

        val rawInner = StringBuilder()
        if (innerStart <= innerEnd) {
            var cursor = innerStart
            for ((value, start, end) in evaluated) {
                if (start > cursor) rawInner.append(text, cursor, start)
                rawInner.append(value)
                cursor = end + 1
            }
            if (cursor <= innerEnd) rawInner.append(text, cursor, innerEnd + 1)
        }

        val call = MacroCall(
            name = name,
            args = args,
            flags = flags,
            isScoped = scoped != null,
            rawInner = rawInner.toString(),
            globalOffset = ctx.contextOffset + node.startOffset,
            env = ctx.env,
        )
        return resolveMacro(call)
    }

    private fun resolveMacro(call: MacroCall): String {
        val raw = "{{${call.rawInner}}}"
        if (call.name.isEmpty()) return raw
        val dynamic = call.env.dynamicMacros[call.name.lowercase()]
        val def: MacroDefinition = when (dynamic) {
            is DynamicMacro.Value -> MacroDefinition(call.name) { dynamic.value }
            is DynamicMacro.Function -> MacroDefinition(call.name) { dynamic.fn() }
            null -> registry.get(call.name) ?: return raw
        }
        return try {
            val result = registry.execute(call, def, this)
            call.env.postProcess(result)
        } catch (e: Exception) {
            // ST returns the raw macro for runtime errors and internal handler errors alike.
            raw
        }
    }

    private fun evaluateVariableExpr(expr: VariableExpr, ctx: Context): String {
        val vars = if (expr.isGlobal) ctx.env.state.globalVariables else ctx.env.state.localVariables
        val name = expr.name
        var cached: String? = null
        val lazyValue: () -> String = {
            cached ?: evaluateVariableValue(expr.value.orEmpty(), ctx).also { cached = it }
        }
        fun norm(v: Any?) = MacroVariables.stringify(v)
        fun isFalsy(v: Any?) = MacroVariables.isFalsy(v) || isFalseBoolean(norm(v))
        fun compare(op: (Double, Double) -> Boolean): String {
            val current = vars.get(name).let { if (it is Double) it else JsNumbers.toNumber(it.toString()) }
            val other = JsNumbers.toNumber(lazyValue())
            if (current.isNaN() || other.isNaN()) return "false"
            return op(current, other).toString()
        }
        return when (expr.operator) {
            null -> norm(vars.get(name))
            "=" -> { vars.set(name, lazyValue()); "" }
            "++" -> norm(vars.inc(name))
            "--" -> norm(vars.dec(name))
            "+=" -> { vars.add(name, lazyValue()); "" }
            "-=" -> {
                val num = JsNumbers.toNumber(lazyValue())
                if (!num.isNaN()) vars.add(name, -num)
                ""
            }
            "||" -> vars.get(name).let { if (isFalsy(it)) lazyValue() else norm(it) }
            "??" -> if (vars.has(name)) norm(vars.get(name)) else lazyValue()
            "||=" -> vars.get(name).let {
                if (isFalsy(it)) {
                    vars.set(name, lazyValue()); lazyValue()
                } else {
                    norm(it)
                }
            }
            "??=" -> if (!vars.has(name)) {
                vars.set(name, lazyValue()); lazyValue()
            } else {
                norm(vars.get(name))
            }
            "==" -> (norm(vars.get(name)) == lazyValue()).toString()
            "!=" -> (norm(vars.get(name)) != lazyValue()).toString()
            ">" -> compare { a, b -> a > b }
            ">=" -> compare { a, b -> a >= b }
            "<" -> compare { a, b -> a < b }
            "<=" -> compare { a, b -> a <= b }
            else -> ""
        }
    }

    private fun evaluateVariableValue(elements: List<CstElement>, ctx: Context): String {
        if (elements.isEmpty()) return ""
        val text = ctx.text
        val start = elements.minOf { it.startOffset }
        val end = elements.maxOf { it.endOffset }
        val nested = elements.filterIsInstance<MacroNode>().sortedBy { it.startOffset }
        if (nested.isEmpty()) return text.substring(start, end + 1).jsTrim()
        val sb = StringBuilder()
        var cursor = start
        for (m in nested) {
            if (m.startOffset > cursor) sb.append(text, cursor, m.startOffset)
            sb.append(if (m.complete) evaluateMacroNode(m, ctx, null) else text.substring(m.startOffset, m.endOffset + 1))
            cursor = m.endOffset + 1
        }
        if (cursor <= end) sb.append(text, cursor, end + 1)
        return sb.toString().jsTrim()
    }

    // ---------------------------------------------------------------- scoped macros

    private class MacroInfo(val name: String, val isClosing: Boolean, val argCount: Int)

    private fun extractMacroInfo(node: MacroNode): MacroInfo? {
        if (node.variable != null || !node.complete) return null
        val name = node.name
        if (name.isEmpty()) return null
        var isClosing = node.flags.any { it.image == "/" }
        val args = node.arguments.orEmpty()
        if (!isClosing && name == "//") {
            val first = args.firstOrNull()?.firstToken()
            if (first != null && first.image.startsWith("/")) isClosing = true
        }
        return MacroInfo(name, isClosing, args.size)
    }

    private fun canAcceptScopedContent(node: MacroNode, name: String): Boolean {
        val def = registry.getPrimary(name) ?: return true
        if (def.list != null) return false
        val newCount = node.arguments.orEmpty().size + 1
        return newCount >= def.minArgs && newCount <= def.maxArgs
    }

    private class Info(val index: Int, val item: Item, val name: String, val isClosing: Boolean) {
        var matched = false
    }

    private fun processScopedMacros(items: List<Item>): List<Item> {
        val infos = ArrayList<Info>()
        items.forEachIndexed { idx, item ->
            val node = item.node ?: return@forEachIndexed
            val info = extractMacroInfo(node) ?: return@forEachIndexed
            infos += Info(idx, item, info.name, info.isClosing)
        }
        val pairs = ArrayList<Pair<Int, Int>>()
        val insideScope = HashSet<Int>()
        for (k in infos.indices) {
            val open = infos[k]
            if (open.isClosing || open.matched || open.index in insideScope) continue
            val closingIdx = findMatchingClosing(infos, k)
            if (closingIdx == -1) continue
            if (!canAcceptScopedContent(open.item.node!!, open.name)) {
                open.item.keepRaw = true
                infos[closingIdx].item.keepRaw = true
                open.matched = true
                infos[closingIdx].matched = true
                continue
            }
            open.matched = true
            infos[closingIdx].matched = true
            val closingIndex = infos[closingIdx].index
            pairs += open.index to closingIndex
            for (j in open.index + 1 until closingIndex) insideScope += j
        }
        for (info in infos) if (info.isClosing && !info.matched) info.item.keepRaw = true
        if (pairs.isEmpty()) return items
        val remove = HashSet<Int>()
        for ((openIdx, closeIdx) in pairs) {
            val opening = items[openIdx]
            val closing = items[closeIdx]
            opening.scoped = Scoped(opening.endOffset + 1, closing.startOffset - 1, closing.endOffset)
            for (j in openIdx + 1..closeIdx) remove += j
        }
        return items.filterIndexed { idx, _ -> idx !in remove }
    }

    private fun findMatchingClosing(infos: List<Info>, openingIdx: Int): Int {
        val target = infos[openingIdx].name.lowercase()
        var depth = 1
        for (k in openingIdx + 1 until infos.size) {
            val info = infos[k]
            if (info.name.lowercase() != target || info.matched) continue
            if (info.isClosing) {
                depth--
                if (depth == 0) return k
            } else if (canAcceptScopedContent(info.item.node!!, info.name)) {
                depth++
            }
        }
        return -1
    }

    /** Top-level `{{else}}` split for `{{if}}` (port of `splitOnTopLevelElse`). */
    fun splitOnTopLevelElse(content: String): Pair<String, String?> {
        val doc = MacroParser.parseDocument(content)
        var depth = 0
        for (el in doc.elements) {
            val node = el as? MacroNode ?: continue
            val info = extractMacroInfo(node) ?: continue
            if (info.name == "if" && !info.isClosing && info.argCount == 1) {
                depth++
            } else if (info.name == "if" && info.isClosing) {
                depth--
            } else if (info.name == "else" && depth == 0) {
                return content.substring(0, node.startOffset) to content.substring(node.endOffset + 1)
            }
        }
        return content to null
    }

    // ---------------------------------------------------------------- processors

    private fun preProcess(text: String): String {
        var result = LEGACY_TIME.replace(text) { "{{time::${it.groupValues[1]}}}" }
        result = result
            .replace(USER_MARKER, "{{user}}")
            .replace(BOT_MARKER, "{{char}}")
            .replace(CHAR_MARKER, "{{char}}")
            .replace(GROUP_MARKER, "{{group}}")
            .replace(CHAR_IF_NOT_GROUP_MARKER, "{{charIfNotGroup}}")
        return result
    }

    private fun postProcess(text: String): String {
        var result = UNESCAPE_BRACES.replace(text, "$1")
        result = LEGACY_TRIM.replace(result, "")
        result = result.replace(ELSE_MARKER, "")
        return result
    }

    /** Thrown by `{{original}}` when no original value was provided (ST throws a TypeError there). */
    class OriginalMissing : RuntimeException()

    companion object {
        /** Marker used by `{{else}}` (same control characters as ST). */
        const val ELSE_MARKER = "\u0000\u001FELSE\u001F\u0000"

        private val LEGACY_TIME = Regex("\\{\\{time_(UTC[+-]\\d+)\\}\\}", RegexOption.IGNORE_CASE)
        private val USER_MARKER = Regex("<USER>", RegexOption.IGNORE_CASE)
        private val BOT_MARKER = Regex("<BOT>", RegexOption.IGNORE_CASE)
        private val CHAR_MARKER = Regex("<CHAR>", RegexOption.IGNORE_CASE)
        private val GROUP_MARKER = Regex("<GROUP>", RegexOption.IGNORE_CASE)
        private val CHAR_IF_NOT_GROUP_MARKER = Regex("<CHARIFNOTGROUP>", RegexOption.IGNORE_CASE)
        private val UNESCAPE_BRACES = Regex("\\\\([\\{\\}])")
        private val LEGACY_TRIM = Regex("(?:\\r?\\n)*\\{\\{trim\\}\\}(?:\\r?\\n)*", RegexOption.IGNORE_CASE)

        /** Port of `MacroEngine.trimScopedContent` (trim + dedent by the first line's indent). */
        fun trimScopedContent(content: String): String {
            if (content.isEmpty()) return ""
            val lines = content.split("\n")
            var baseIndent = 0
            for (line in lines) {
                if (line.jsTrim().isNotEmpty()) {
                    baseIndent = line.takeWhile { it == ' ' || it == '\t' }.length
                    break
                }
            }
            if (baseIndent == 0) return content.jsTrim()
            return lines.joinToString("\n") { line ->
                val indent = line.takeWhile { it == ' ' || it == '\t' }.length
                if (indent >= baseIndent) line.substring(baseIndent) else line.jsTrimStart()
            }.jsTrim()
        }
    }
}

/** JavaScript `String.prototype.trim()` (Unicode whitespace + line terminators). */
internal fun String.jsTrim(): String = trim { isJsWhitespace(it) }

internal fun String.jsTrimStart(): String = trimStart { isJsWhitespace(it) }

internal fun String.jsTrimEnd(): String = trimEnd { isJsWhitespace(it) }
