package com.terra7018.hackers

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

private val codeTag = Regex("<(pre|code)(?=[\\s>])", RegexOption.IGNORE_CASE)

internal fun formatBodyHtml(
    html: String,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener,
): AnnotatedString = if (codeTag.containsMatchIn(html)) {
    CodeBodyBuilder(linkStyles, linkInteractionListener).format(Jsoup.parseBodyFragment(html).body())
} else {
    AnnotatedString.fromHtml(html, linkStyles, linkInteractionListener)
}

private class CodeBodyBuilder(
    private val linkStyles: TextLinkStyles,
    private val linkListener: LinkInteractionListener,
) {
    private val text = AnnotatedString.Builder()
    private var pendingBreaks = 0
    private var pendingSpace = false
    private var lastChar: Char? = null

    fun format(body: Element): AnnotatedString {
        visit(body, preserveWhitespace = false)
        return text.toAnnotatedString()
    }

    private fun visit(node: Node, preserveWhitespace: Boolean) {
        when (node) {
            is TextNode -> appendText(node.wholeText, preserveWhitespace)
            is Element -> when (node.normalName()) {
                "br" -> if (preserveWhitespace) append('\n') else pendingBreaks++
                "pre" -> {
                    blockBreak()
                    flushSeparators()
                    styled(node, SpanStyle(fontFamily = FontFamily.Monospace), preserveWhitespace = true)
                    blockBreak()
                }
                "code" -> if (preserveWhitespace) {
                    children(node, preserveWhitespace = true)
                } else {
                    flushSeparators()
                    styled(node, SpanStyle(fontFamily = FontFamily.Monospace), preserveWhitespace = true)
                }
                "p", "blockquote" -> {
                    blockBreak()
                    children(node, preserveWhitespace)
                    blockBreak()
                }
                "i", "em" -> styled(node, SpanStyle(fontStyle = FontStyle.Italic), preserveWhitespace)
                "b", "strong" -> styled(node, SpanStyle(fontWeight = FontWeight.Bold), preserveWhitespace)
                "a" -> {
                    val url = node.attr("href")
                    if (url.isEmpty()) {
                        children(node, preserveWhitespace)
                    } else {
                        if (!preserveWhitespace) flushSeparators()
                        val link = text.pushLink(LinkAnnotation.Url(url, linkStyles, linkListener))
                        children(node, preserveWhitespace)
                        text.pop(link)
                    }
                }
                else -> children(node, preserveWhitespace)
            }
        }
    }

    private fun children(node: Element, preserveWhitespace: Boolean) {
        node.childNodes().forEach { visit(it, preserveWhitespace) }
    }

    private fun styled(node: Element, style: SpanStyle, preserveWhitespace: Boolean) {
        val index = text.pushStyle(style)
        children(node, preserveWhitespace)
        text.pop(index)
    }

    private fun blockBreak() {
        if (lastChar != '\n') pendingBreaks = maxOf(1, pendingBreaks)
        pendingSpace = false
    }

    private fun flushSeparators() {
        if (lastChar != null) {
            if (pendingBreaks > 0) repeat(pendingBreaks) { append('\n') }
            else if (pendingSpace && lastChar != '\n') append(' ')
        }
        pendingBreaks = 0
        pendingSpace = false
    }

    private fun appendText(value: String, preserveWhitespace: Boolean) {
        for (char in value) {
            if (!preserveWhitespace && char in " \t\r\n\u000c") {
                pendingSpace = true
            } else {
                flushSeparators()
                append(char)
            }
        }
    }

    private fun append(char: Char) {
        text.append(char)
        lastChar = char
    }
}
