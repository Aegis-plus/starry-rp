package com.aegisplus.starry.feature.chat.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.CustomNode
import org.commonmark.node.Document
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser
import org.commonmark.node.Text as TextNode

/** Colors used when rendering chat markdown. */
data class MarkdownColors(
    /** Dialogue in `"quotes"`. */
    val quote: Color,
    val codeBackground: Color,
    val link: Color,
    val blockQuote: Color,
)

/**
 * Renders chat markdown to an [AnnotatedString] with commonmark (no WebView/HTML), close to what
 * SillyTavern shows: `*actions*` italic, `**bold**`, `~~strike~~`, `` `code` ``, code blocks,
 * headings, lists, block quotes, dialogue in `"quotes"` tinted, and single newlines kept as line
 * breaks (ST uses showdown with `simpleLineBreaks`). Raw HTML is shown as text.
 */
object ChatMarkdown {
    private val parser: Parser = Parser.builder()
        .extensions(listOf(StrikethroughExtension.create()))
        .build()

    fun render(markdown: String, colors: MarkdownColors): AnnotatedString {
        val document = parser.parse(markdown)
        return buildAnnotatedString {
            Renderer(this, colors).render(document)
        }
    }

    private class Renderer(
        private val out: AnnotatedString.Builder,
        private val colors: MarkdownColors,
    ) : AbstractVisitor() {
        private var inQuote = false
        private var listDepth = 0

        fun render(document: Node) = document.accept(this)

        /** Separates consecutive blocks: a blank line, or a single newline inside list items. */
        private fun blockSeparator(node: Node) {
            if (node.previous == null) return
            out.append(if (node.parent is ListItem) "\n" else "\n\n")
        }

        override fun visit(paragraph: Paragraph) {
            blockSeparator(paragraph)
            visitChildren(paragraph)
        }

        override fun visit(heading: Heading) {
            blockSeparator(heading)
            val size = when (heading.level) {
                1 -> 1.5.em
                2 -> 1.3.em
                3 -> 1.15.em
                else -> 1.em
            }
            styled(SpanStyle(fontWeight = FontWeight.Bold, fontSize = size)) { visitChildren(heading) }
        }

        override fun visit(blockQuote: BlockQuote) {
            blockSeparator(blockQuote)
            styled(SpanStyle(color = colors.blockQuote, fontStyle = FontStyle.Italic)) { visitChildren(blockQuote) }
        }

        override fun visit(bulletList: BulletList) {
            blockSeparator(bulletList)
            listDepth++
            var item = bulletList.firstChild
            while (item != null) {
                if (item.previous != null) out.append('\n')
                out.append("  ".repeat(listDepth - 1) + "• ")
                visitChildren(item)
                item = item.next
            }
            listDepth--
        }

        override fun visit(orderedList: OrderedList) {
            blockSeparator(orderedList)
            listDepth++
            var number = orderedList.markerStartNumber ?: 1
            val delimiter = orderedList.markerDelimiter ?: "."
            var item = orderedList.firstChild
            while (item != null) {
                if (item.previous != null) out.append('\n')
                out.append("  ".repeat(listDepth - 1) + "$number$delimiter ")
                number++
                visitChildren(item)
                item = item.next
            }
            listDepth--
        }

        override fun visit(fencedCodeBlock: FencedCodeBlock) {
            blockSeparator(fencedCodeBlock)
            codeBlock(fencedCodeBlock.literal)
        }

        override fun visit(indentedCodeBlock: IndentedCodeBlock) {
            blockSeparator(indentedCodeBlock)
            codeBlock(indentedCodeBlock.literal)
        }

        private fun codeBlock(literal: String) {
            styled(SpanStyle(fontFamily = FontFamily.Monospace, background = colors.codeBackground)) {
                out.append(literal.trimEnd('\n'))
            }
        }

        override fun visit(htmlBlock: HtmlBlock) {
            blockSeparator(htmlBlock)
            appendText(htmlBlock.literal.trimEnd('\n'))
        }

        override fun visit(thematicBreak: ThematicBreak) {
            blockSeparator(thematicBreak)
            out.append("———")
        }

        override fun visit(emphasis: Emphasis) {
            styled(SpanStyle(fontStyle = FontStyle.Italic)) { visitChildren(emphasis) }
        }

        override fun visit(strongEmphasis: StrongEmphasis) {
            styled(SpanStyle(fontWeight = FontWeight.Bold)) { visitChildren(strongEmphasis) }
        }

        override fun visit(customNode: CustomNode) {
            if (customNode is Strikethrough) {
                styled(SpanStyle(textDecoration = TextDecoration.LineThrough)) { visitChildren(customNode) }
            } else {
                visitChildren(customNode)
            }
        }

        override fun visit(code: Code) {
            styled(SpanStyle(fontFamily = FontFamily.Monospace, background = colors.codeBackground)) {
                out.append(code.literal)
            }
        }

        override fun visit(link: Link) {
            styled(SpanStyle(color = colors.link, textDecoration = TextDecoration.Underline)) { visitChildren(link) }
        }

        override fun visit(image: Image) {
            visitChildren(image)
        }

        override fun visit(htmlInline: HtmlInline) = appendText(htmlInline.literal)

        override fun visit(softLineBreak: SoftLineBreak) {
            out.append('\n')
        }

        override fun visit(hardLineBreak: HardLineBreak) {
            out.append('\n')
        }

        override fun visit(text: TextNode) = appendText(text.literal)

        /** Appends text, tinting dialogue between straight or curly double quotes. */
        private fun appendText(text: String) {
            var start = 0
            for (i in text.indices) {
                val c = text[i]
                val opens = !inQuote && (c == '"' || c == '“')
                val closes = inQuote && (c == '"' || c == '”')
                when {
                    opens -> {
                        appendPlain(text, start, i)
                        inQuote = true
                        start = i
                    }
                    closes -> {
                        appendQuoted(text, start, i + 1)
                        inQuote = false
                        start = i + 1
                    }
                }
            }
            if (inQuote) appendQuoted(text, start, text.length) else appendPlain(text, start, text.length)
        }

        private fun appendPlain(text: String, from: Int, to: Int) {
            if (to > from) out.append(text, from, to)
        }

        private fun appendQuoted(text: String, from: Int, to: Int) {
            if (to > from) styled(SpanStyle(color = colors.quote)) { out.append(text, from, to) }
        }

        private inline fun styled(style: SpanStyle, block: () -> Unit) {
            val index = out.pushStyle(style)
            try {
                block()
            } finally {
                out.pop(index)
            }
        }
    }
}
