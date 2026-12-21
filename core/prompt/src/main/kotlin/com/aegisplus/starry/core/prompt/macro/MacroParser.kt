package com.aegisplus.starry.core.prompt.macro

/**
 * Port of SillyTavern 1.19.1 `MacroParser.js` (a Chevrotain CST parser with error recovery).
 *
 * Grammar:
 * ```
 * document  := (Plaintext | OpenBrace | macro | MacroStart)*
 * macro     := MacroStart (Flag | FilterFlag)* (variableExpr | macroBody) MacroEnd
 * macroBody := (DoubleSlash | MacroIdentifier) arguments?
 * arguments := DoubleColon argument (DoubleColon argument)* | Colon? argumentAllowingColons
 * ```
 * Recovery is approximated like Chevrotain does it in practice: a missing `}}` makes the macro
 * "incomplete" (the walker then treats its tokens as plain text while keeping nested complete
 * macros), a single stray token right before `}}` is deleted, and an unparseable token at document
 * level stops the document (the remaining text stays literal).
 */
internal sealed interface CstElement {
    val startOffset: Int
    val endOffset: Int
}

internal class TokenElement(val token: Token) : CstElement {
    override val startOffset get() = token.start
    override val endOffset get() = token.end
}

internal class ArgumentNode(val elements: List<CstElement>) {
    /** Range covering all child tokens and nested macros, or null when the argument is empty. */
    val location: IntRange?
        get() = if (elements.isEmpty()) null else elements.minOf { it.startOffset }..elements.maxOf { it.endOffset }

    fun firstToken(): Token? = elements.filterIsInstance<TokenElement>().minByOrNull { it.startOffset }?.token
}

internal class VariableExpr(
    val isGlobal: Boolean,
    val name: String,
    val operator: String?,
    /** Value elements (after `=`, `+=`, ...); null when the operator takes no value. */
    val value: List<CstElement>?,
)

internal class MacroNode(
    val start: Token,
    /** Null when the closing `}}` is missing (recovery); such nodes are flattened to plain text. */
    val end: Token?,
    val flags: List<Token>,
    val identifier: Token?,
    val arguments: List<ArgumentNode>?,
    val variable: VariableExpr?,
    /** Every token and nested macro of this node, in source order (for flattening). */
    val children: List<CstElement>,
) : CstElement {
    val complete: Boolean get() = end != null && (identifier != null || variable != null)
    override val startOffset get() = start.start
    override val endOffset get() = end?.end ?: children.maxOfOrNull { it.endOffset } ?: start.end
    val name: String get() = identifier?.image.orEmpty()
}

internal class ParsedDocument(val elements: List<CstElement>)

internal object MacroParser {

    fun parseDocument(input: String): ParsedDocument = Parser(MacroLexer.tokenize(input)).document()

    private class Parser(private val tokens: List<Token>) {
        private var i = 0

        private fun la(k: Int = 0): Token? = tokens.getOrNull(i + k)
        private fun laType(k: Int = 0): TokenType? = la(k)?.type

        fun document(): ParsedDocument {
            val elements = ArrayList<CstElement>()
            while (i < tokens.size) {
                val t = tokens[i]
                when (t.type) {
                    TokenType.Plaintext, TokenType.PlaintextOpenBrace -> {
                        elements += TokenElement(t); i++
                    }
                    TokenType.MacroStart -> when (laType(1)) {
                        TokenType.MacroFlag, TokenType.MacroFilterFlag, TokenType.VarLocalPrefix,
                        TokenType.VarGlobalPrefix, TokenType.MacroDoubleSlash, TokenType.MacroIdentifier,
                        -> elements += macro()
                        TokenType.Plaintext, TokenType.PlaintextOpenBrace, TokenType.MacroStart, null -> {
                            elements += TokenElement(t); i++
                        }
                        // No viable alternative: Chevrotain's MANY stops, the rest is not parsed.
                        else -> return ParsedDocument(elements)
                    }
                    else -> return ParsedDocument(elements)
                }
            }
            return ParsedDocument(elements)
        }

        private fun macro(): MacroNode {
            val children = ArrayList<CstElement>()
            val start = tokens[i++]
            children += TokenElement(start)
            val flags = ArrayList<Token>()
            while (laType() == TokenType.MacroFlag || laType() == TokenType.MacroFilterFlag) {
                val f = tokens[i++]
                flags += f
                children += TokenElement(f)
            }
            var identifier: Token? = null
            var arguments: List<ArgumentNode>? = null
            var variable: VariableExpr? = null
            when (laType()) {
                TokenType.VarLocalPrefix, TokenType.VarGlobalPrefix -> variable = variableExpr(children)
                TokenType.MacroDoubleSlash, TokenType.MacroIdentifier -> {
                    identifier = tokens[i++]
                    children += TokenElement(identifier)
                    if (laType() in ARG_START) arguments = arguments(children)
                }
                else -> return MacroNode(start, null, flags, null, null, null, children)
            }
            val end = when {
                laType() == TokenType.MacroEnd -> tokens[i++]
                laType(1) == TokenType.MacroEnd && laType() !in CAN_FOLLOW_MACRO -> {
                    // Single token deletion.
                    i++
                    tokens[i++]
                }
                else -> null
            }
            end?.let { children += TokenElement(it) }
            return MacroNode(start, end, flags, identifier, arguments, variable, children)
        }

        private fun variableExpr(children: MutableList<CstElement>): VariableExpr {
            val scope = tokens[i++]
            children += TokenElement(scope)
            var name = ""
            if (laType() == TokenType.VarIdentifier) {
                val id = tokens[i++]
                children += TokenElement(id)
                name = id.image
            }
            var operator: String? = null
            var value: List<CstElement>? = null
            if (laType() == TokenType.VarOperator) {
                val op = tokens[i++]
                children += TokenElement(op)
                operator = op.image
                if (op.image != "++" && op.image != "--") {
                    val v = ArrayList<CstElement>()
                    while (true) {
                        when (laType()) {
                            TokenType.MacroStart -> v += macro()
                            TokenType.Identifier, TokenType.Unknown -> v += TokenElement(tokens[i++])
                            else -> break
                        }
                    }
                    children += v
                    value = v
                }
            }
            return VariableExpr(scope.type == TokenType.VarGlobalPrefix, name, operator, value)
        }

        private fun arguments(children: MutableList<CstElement>): List<ArgumentNode> {
            val result = ArrayList<ArgumentNode>()
            if (laType() == TokenType.ArgsDoubleColon) {
                children += TokenElement(tokens[i++])
                while (true) {
                    val arg = argument(allowDoubleColons = false)
                    result += arg
                    children += arg.elements
                    if (laType() == TokenType.ArgsDoubleColon) {
                        children += TokenElement(tokens[i++])
                    } else {
                        break
                    }
                }
            } else {
                if (laType() == TokenType.ArgsColon) children += TokenElement(tokens[i++])
                val arg = argument(allowDoubleColons = true)
                result += arg
                children += arg.elements
            }
            return result
        }

        private fun argument(allowDoubleColons: Boolean): ArgumentNode {
            val elements = ArrayList<CstElement>()
            while (true) {
                when (laType()) {
                    TokenType.MacroStart -> elements += macro()
                    TokenType.Identifier, TokenType.Unknown, TokenType.ArgsColon, TokenType.ArgsEquals,
                    TokenType.ArgsQuote,
                    -> elements += TokenElement(tokens[i++])
                    TokenType.ArgsDoubleColon -> if (allowDoubleColons) elements += TokenElement(tokens[i++]) else break
                    else -> break
                }
            }
            return ArgumentNode(elements)
        }

        companion object {
            val ARG_START = setOf(
                TokenType.ArgsDoubleColon, TokenType.ArgsColon, TokenType.MacroStart, TokenType.Identifier,
                TokenType.Unknown, TokenType.ArgsEquals, TokenType.ArgsQuote,
            )

            /** Tokens that may legally follow a macro; with these, Chevrotain inserts `}}` instead of deleting. */
            val CAN_FOLLOW_MACRO = setOf(
                TokenType.Plaintext, TokenType.PlaintextOpenBrace, TokenType.MacroStart, TokenType.Identifier,
                TokenType.Unknown, TokenType.ArgsColon, TokenType.ArgsEquals, TokenType.ArgsQuote,
                TokenType.ArgsDoubleColon, TokenType.MacroEnd,
            )
        }
    }
}
