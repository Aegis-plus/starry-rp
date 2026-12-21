package com.aegisplus.starry.core.prompt

/**
 * The subset of Handlebars that ST story strings use: `{{var}}`, `{{{var}}}`,
 * `{{#if x}}…{{else}}…{{/if}}`, `{{#unless x}}…{{/unless}}`, `~` whitespace control.
 * Compiled with `noEscape`. Unknown identifiers go to [helperMissing] (ST substitutes them as
 * macros); `{{trim}}` is a registered helper that returns the literal `{{trim}}`.
 */
internal object StoryString {
    private sealed interface Node
    private data class Text(val text: String) : Node
    private data class Var(val name: String, val raw: String) : Node
    private data class Block(val kind: String, val arg: String, val then: List<Node>, val otherwise: List<Node>) : Node

    private data class Tag(val start: Int, val end: Int, val body: String, val trimLeft: Boolean, val trimRight: Boolean)

    fun render(template: String, params: Map<String, String>, helperMissing: (String) -> String): String {
        val tags = scan(template)
        val pieces = ArrayList<Any>() // String text or Tag
        var cursor = 0
        for (t in tags) {
            pieces += template.substring(cursor, t.start)
            pieces += t
            cursor = t.end
        }
        pieces += template.substring(cursor)
        // Apply ~ whitespace control.
        for (i in pieces.indices) {
            val t = pieces[i] as? Tag ?: continue
            if (t.trimLeft && i > 0) pieces[i - 1] = (pieces[i - 1] as String).trimEnd()
            if (t.trimRight && i + 1 < pieces.size) pieces[i + 1] = (pieces[i + 1] as String).trimStart()
        }
        var pos = 0
        fun parse(until: Set<String>): Pair<List<Node>, String?> {
            val out = ArrayList<Node>()
            while (pos < pieces.size) {
                when (val p = pieces[pos++]) {
                    is String -> if (p.isNotEmpty()) out += Text(p)
                    is Tag -> {
                        val body = p.body
                        when {
                            body.startsWith("#") -> {
                                val parts = body.substring(1).trim().split(Regex("\\s+"), limit = 2)
                                val kind = parts[0]
                                val arg = parts.getOrElse(1) { "" }
                                val (thenNodes, stop) = parse(setOf("else", "/$kind"))
                                val elseNodes = if (stop == "else") parse(setOf("/$kind")).first else emptyList()
                                out += Block(kind, arg, thenNodes, elseNodes)
                            }
                            body == "else" || body.startsWith("/") -> if (body in until) return out to body
                            else -> out += Var(body.trim(), p.body)
                        }
                    }
                }
            }
            return out to null
        }
        val nodes = parse(emptySet()).first
        val sb = StringBuilder()
        fun truthy(name: String): Boolean = params[name.trim()].orEmpty().isNotEmpty()
        fun emit(list: List<Node>) {
            for (n in list) {
                when (n) {
                    is Text -> sb.append(n.text)
                    is Var -> when {
                        n.name == "trim" -> sb.append("{{trim}}")
                        params.containsKey(n.name) -> sb.append(params[n.name])
                        n.name.startsWith("this.") || n.name.startsWith("@") -> Unit
                        else -> sb.append(helperMissing(n.name))
                    }
                    is Block -> when (n.kind) {
                        "if" -> emit(if (truthy(n.arg)) n.then else n.otherwise)
                        "unless" -> emit(if (!truthy(n.arg)) n.then else n.otherwise)
                        else -> emit(n.then)
                    }
                }
            }
        }
        emit(nodes)
        return sb.toString()
    }

    private fun scan(t: String): List<Tag> {
        val out = ArrayList<Tag>()
        var i = 0
        while (true) {
            val open = t.indexOf("{{", i)
            if (open < 0) break
            // Escaped mustache `\{{` is literal in Handlebars.
            if (open > 0 && t[open - 1] == '\\') {
                i = open + 2
                continue
            }
            val triple = t.startsWith("{{{", open)
            val close = t.indexOf(if (triple) "}}}" else "}}", open + 2)
            if (close < 0) break
            val end = close + if (triple) 3 else 2
            var body = t.substring(open + if (triple) 3 else 2, close)
            var trimLeft = false
            var trimRight = false
            if (body.startsWith("~")) {
                trimLeft = true
                body = body.substring(1)
            }
            if (body.endsWith("~")) {
                trimRight = true
                body = body.dropLast(1)
            }
            out += Tag(open, end, body.trim(), trimLeft, trimRight)
            i = end
        }
        return out
    }
}
