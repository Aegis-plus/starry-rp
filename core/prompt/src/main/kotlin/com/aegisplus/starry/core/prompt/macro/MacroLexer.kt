package com.aegisplus.starry.core.prompt.macro

/**
 * Port of SillyTavern 1.19.1 `public/scripts/macros/engine/MacroLexer.js` (a Chevrotain multi-mode
 * lexer). Token order inside each mode matters: like Chevrotain, the first pattern that matches at
 * the current position wins. Skipped tokens (whitespace, lookaheads, "mode popper") only change
 * the mode stack. When nothing matches, characters are dropped one by one (Chevrotain's lexer
 * error recovery) until something matches again.
 */
internal enum class TokenType {
    Plaintext,
    PlaintextOpenBrace,
    MacroStart,
    MacroFlag,
    MacroFilterFlag,
    MacroDoubleSlash,
    MacroIdentifier,
    MacroEnd,
    ArgsDoubleColon,
    ArgsColon,
    ArgsEquals,
    ArgsQuote,
    Identifier,
    VarLocalPrefix,
    VarGlobalPrefix,
    VarIdentifier,
    VarOperator,
    Unknown,
}

internal data class Token(val type: TokenType, val image: String, val start: Int) {
    /** Inclusive end offset, like Chevrotain's `endOffset`. */
    val end: Int get() = start + image.length - 1
}

private enum class Mode { Plaintext, MacroDef, MacroIdentifierEnd, MacroArgs, VarIdentifier, VarAfterIdentifier, VarValue }

internal object MacroLexer {
    private val identifier = Regex("[a-zA-Z][A-Za-z0-9_\\-]*")
    private val varIdentifier = Regex("[a-zA-Z](?:[A-Za-z0-9_\\-]*[A-Za-z0-9_])?")

    /** Variable operators, longest first (order from MacroLexer.js). */
    private val varOperators = listOf("++", "--", "??=", "??", "||=", "||", "-=", "==", "!=", ">=", ">", "<=", "<", "+=", "=")
    private val valueOperators = varOperators.drop(2).toSet()

    fun tokenize(input: String): List<Token> {
        val tokens = ArrayList<Token>()
        val modes = ArrayDeque<Mode>().apply { addLast(Mode.Plaintext) }
        var pos = 0
        val n = input.length

        fun push(mode: Mode) = modes.addLast(mode)
        fun pop() {
            if (modes.size > 1) modes.removeLast()
        }
        fun at(regex: Regex): String? = regex.matchAt(input, pos)?.value
        fun whitespaceLen(): Int {
            var i = pos
            while (i < n && isJsWhitespace(input[i])) i++
            return i - pos
        }
        fun plaintextLen(): Int {
            var i = pos
            while (i < n && !(input[i] == '{' && i + 1 < n && input[i + 1] == '{')) i++
            return i - pos
        }
        fun startsWith(s: String) = input.startsWith(s, pos)
        fun emit(type: TokenType, image: String) {
            tokens += Token(type, image, pos)
            pos += image.length
        }
        fun isUnknownAt(): Boolean {
            if (pos >= n) return false
            val c = input[pos]
            return c != '}' || !(pos + 1 < n && input[pos + 1] == '}')
        }
        fun emitUnknown() = emit(TokenType.Unknown, input.substring(pos, pos + 1))

        // Each mode step returns true when it matched something (consumed or changed mode).
        fun step(): Boolean {
            when (modes.last()) {
                Mode.Plaintext -> {
                    plaintextLen().takeIf { it > 0 }?.let { emit(TokenType.Plaintext, input.substring(pos, pos + it)); return true }
                    if (startsWith("{{{")) { emit(TokenType.PlaintextOpenBrace, "{"); return true }
                    if (startsWith("{{")) { emit(TokenType.MacroStart, "{{"); push(Mode.MacroDef); return true }
                    return false
                }
                Mode.MacroDef -> {
                    if (startsWith("}}")) { emit(TokenType.MacroEnd, "}}"); pop(); return true }
                    if (startsWith("//")) { emit(TokenType.MacroDoubleSlash, "//"); push(Mode.MacroArgs); return true }
                    if (startsWith(".")) { emit(TokenType.VarLocalPrefix, "."); push(Mode.VarIdentifier); return true }
                    if (startsWith("$")) { emit(TokenType.VarGlobalPrefix, "$"); push(Mode.VarIdentifier); return true }
                    if (pos < n && input[pos] in "!?~#/") { emit(TokenType.MacroFlag, input[pos].toString()); return true }
                    if (startsWith(">")) { emit(TokenType.MacroFilterFlag, ">"); return true }
                    whitespaceLen().takeIf { it > 0 }?.let { pos += it; return true }
                    at(identifier)?.let { emit(TokenType.MacroIdentifier, it); push(Mode.MacroIdentifierEnd); return true }
                    pop() // ModePopper
                    return true
                }
                Mode.MacroIdentifierEnd -> {
                    if (startsWith("}}")) { pop(); return true } // BeforeEnd
                    // EndOfIdentifier: whitespace, or lookahead for ':' / '|' / '}'
                    val ws = whitespaceLen()
                    if (ws > 0 || (pos < n && input[pos] in ":|}")) {
                        pos += ws
                        pop()
                        push(Mode.MacroArgs)
                        return true
                    }
                    return false
                }
                Mode.MacroArgs -> {
                    if (startsWith("{{")) { emit(TokenType.MacroStart, "{{"); push(Mode.MacroDef); return true }
                    if (startsWith("::")) { emit(TokenType.ArgsDoubleColon, "::"); return true }
                    if (startsWith(":")) { emit(TokenType.ArgsColon, ":"); return true }
                    if (startsWith("=")) { emit(TokenType.ArgsEquals, "="); return true }
                    if (startsWith("\"")) { emit(TokenType.ArgsQuote, "\""); return true }
                    at(identifier)?.let { emit(TokenType.Identifier, it); return true }
                    whitespaceLen().takeIf { it > 0 }?.let { pos += it; return true }
                    if (isUnknownAt()) { emitUnknown(); return true }
                    pop()
                    return true
                }
                Mode.VarIdentifier -> {
                    whitespaceLen().takeIf { it > 0 }?.let { pos += it; return true }
                    at(varIdentifier)?.let {
                        emit(TokenType.VarIdentifier, it)
                        pop()
                        push(Mode.VarAfterIdentifier)
                        return true
                    }
                    pop()
                    return true
                }
                Mode.VarAfterIdentifier -> {
                    whitespaceLen().takeIf { it > 0 }?.let { pos += it; return true }
                    for (op in varOperators) {
                        if (startsWith(op)) {
                            emit(TokenType.VarOperator, op)
                            if (op in valueOperators) {
                                pop()
                                push(Mode.VarValue)
                            }
                            return true
                        }
                    }
                    pop() // BeforeEnd or ModePopper
                    return true
                }
                Mode.VarValue -> {
                    if (startsWith("{{")) { emit(TokenType.MacroStart, "{{"); push(Mode.MacroDef); return true }
                    at(identifier)?.let { emit(TokenType.Identifier, it); return true }
                    whitespaceLen().takeIf { it > 0 }?.let { pos += it; return true }
                    if (isUnknownAt()) { emitUnknown(); return true }
                    pop()
                    return true
                }
            }
        }

        var guard = 0
        while (pos < n) {
            val before = pos
            val beforeDepth = modes.size
            if (!step()) {
                // Lexer error: drop one character (Chevrotain recovery) and retry.
                pos++
                continue
            }
            if (pos == before && modes.size == beforeDepth) {
                // Should not happen; avoid infinite loops on unexpected states.
                if (++guard > 4) pos++
            } else {
                guard = 0
            }
        }
        return tokens
    }
}

/** JavaScript's `\s` character class. */
internal fun isJsWhitespace(c: Char): Boolean = when (c) {
    '\t', '\n', '\u000B', '\u000C', '\r', ' ', '\u00A0', '\u1680', '\u2028', '\u2029', '\u202F', '\u205F', '\u3000', '\uFEFF' -> true
    else -> c in '\u2000'..'\u200A'
}
