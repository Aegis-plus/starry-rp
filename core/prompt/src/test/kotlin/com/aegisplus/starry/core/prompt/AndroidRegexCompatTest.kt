package com.aegisplus.starry.core.prompt

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Android's `java.util.regex` is ICU, which rejects a literal `}` or `]` (and a `{` that does not
 * start a `{n,m}` quantifier) unless it is escaped. The desktop JVM accepts them, so unit tests
 * pass while the app crashes with PatternSyntaxException on the first use (this crashed every chat
 * in F1). This test scans the regex literals of every main source file in the repository.
 */
class AndroidRegexCompatTest {
    private val call = Regex("""(?:Regex|Pattern\.compile|toRegex)\(""")

    @Test
    fun regex_literals_are_valid_for_android_icu() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").exists() }
            ?: fail("repository root not found")
        val problems = mutableListOf<String>()
        var scanned = 0
        root.walkTopDown()
            .onEnter { it.name != "build" && it.name != ".gradle" && !it.name.startsWith(".") }
            .filter { it.isFile && it.extension == "kt" && "/src/main/" in it.invariantSeparatorsPath }
            .forEach { file ->
                val src = file.readText()
                for (match in call.findAll(src)) {
                    val (literal, raw) = literalAfter(src, match.range.last + 1) ?: continue
                    if (!raw && "\${" in literal) continue // string template: not checkable statically
                    scanned++
                    val pattern = if (raw) literal else unescapeKotlin(literal)
                    val bad = icuProblems(pattern)
                    if (bad.isNotEmpty()) {
                        val line = src.substring(0, match.range.first).count { it == '\n' } + 1
                        problems += "${file.relativeTo(root)}:$line  $pattern  -> $bad"
                    }
                }
            }
        assertTrue(scanned > 20, "scanner found only $scanned regex literals; is it still working?")
        assertTrue(problems.isEmpty(), "Regexes Android (ICU) rejects; escape } ] {:\n" + problems.joinToString("\n"))
    }

    @Test
    fun checker_flags_what_icu_rejects() {
        assertTrue(icuProblems("""\{\{char}}""").isNotEmpty())
        assertTrue(icuProblems("""\[[^\]]*]""").isNotEmpty())
        assertTrue(icuProblems("""\{\{char\}\}""").isEmpty())
        assertTrue(icuProblems("""\d{1,2}x{3}[{}\]]""").isEmpty())
    }

    /** The string literal starting at [from] (skipping blanks), and whether it is a raw `"""` string. */
    private fun literalAfter(src: String, from: Int): Pair<String, Boolean>? {
        var i = from
        while (i < src.length && src[i].isWhitespace()) i++
        if (src.startsWith("\"\"\"", i)) {
            val end = src.indexOf("\"\"\"", i + 3).takeIf { it >= 0 } ?: return null
            return src.substring(i + 3, end) to true
        }
        if (i >= src.length || src[i] != '"') return null
        val out = StringBuilder()
        var j = i + 1
        while (j < src.length && src[j] != '"') {
            if (src[j] == '\\' && j + 1 < src.length) {
                out.append(src, j, j + 2)
                j += 2
            } else {
                out.append(src[j++])
            }
        }
        return out.toString() to false
    }

    private fun unescapeKotlin(s: String): String = Regex("""\\(.)""").replace(s) { m ->
        when (val c = m.groupValues[1]) {
            "n" -> "\n"
            "t" -> "\t"
            "r" -> "\r"
            "\\", "\"", "$", "'" -> c
            else -> m.value
        }
    }

    /** Positions of `{`, `}` or `]` that ICU treats as a syntax error. */
    private fun icuProblems(rx: String): List<String> {
        val bad = mutableListOf<String>()
        var i = 0
        var classDepth = 0
        var inQuantifier = false
        while (i < rx.length) {
            val c = rx[i]
            when {
                c == '\\' -> i++
                classDepth > 0 -> if (c == '[') classDepth++ else if (c == ']') classDepth--
                c == '[' -> {
                    classDepth = 1
                    if (rx.getOrNull(i + 1) == '^') i++
                    if (rx.getOrNull(i + 1) == ']') i++
                }
                c == '{' -> if (Regex("""\{\d+(,\d*)?}""").matchesAt(rx, i)) inQuantifier = true else bad += "{ at $i"
                c == '}' -> if (inQuantifier) inQuantifier = false else bad += "} at $i"
                c == ']' -> bad += "] at $i"
            }
            i++
        }
        return bad
    }
}
