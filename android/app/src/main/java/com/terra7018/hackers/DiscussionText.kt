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
import java.net.URI
import java.net.URISyntaxException

private val codeTag = Regex("<(pre|code)(?=[\\s>])", RegexOption.IGNORE_CASE)
private val webLink = Regex(
    """(?<![\p{L}\p{N}_/])https?://[^\s\p{Z}<>"“”‘’。、，．！？：；」』）]+""",
    RegexOption.IGNORE_CASE,
)

internal fun formatBodyHtml(
    html: String,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener,
    linkPlainUrls: Boolean = false,
): AnnotatedString {
    val markup = if (linkPlainUrls) linkSubmissionUrls(html) else html
    return if (codeTag.containsMatchIn(markup)) {
        CodeBodyBuilder(linkStyles, linkInteractionListener).format(Jsoup.parseBodyFragment(markup).body())
    } else {
        AnnotatedString.fromHtml(markup, linkStyles, linkInteractionListener)
    }
}

internal fun linkSubmissionUrls(html: String): String {
    val document = Jsoup.parseBodyFragment(html)
    val body = document.body()
    if (!body.linkTextChildren()) return html
    document.outputSettings().prettyPrint(false)
    return body.html()
}

private fun Element.linkTextChildren(): Boolean {
    if (normalName() in setOf("a", "code", "pre")) return false
    var changed = false
    for (child in childNodes().toList()) {
        changed = when (child) {
            is TextNode -> child.linkWebUrls()
            is Element -> child.linkTextChildren()
            else -> false
        } || changed
    }
    return changed
}

private fun TextNode.linkWebUrls(): Boolean {
    val value = wholeText
    var consumed = 0
    for (match in webLink.findAll(value)) {
        val label = match.value.withoutTrailingPunctuation()
        val url = try {
            val uri = URI(label)
            if (uri.rawAuthority.isNullOrEmpty()) continue
            uri.scheme.lowercase() + label.substring(uri.scheme.length)
        } catch (_: URISyntaxException) {
            continue
        }
        val start = match.range.first
        if (start > consumed) before(TextNode(value.substring(consumed, start)))
        before(Element("a").attr("href", url).appendChild(TextNode(label)))
        consumed = start + label.length
    }
    if (consumed == 0) return false
    if (consumed < value.length) before(TextNode(value.substring(consumed)))
    remove()
    return true
}

private fun String.withoutTrailingPunctuation(): String {
    var extraParens = count { it == ')' } - count { it == '(' }
    var extraBrackets = count { it == ']' } - count { it == '[' }
    var end = length
    while (end > 0) {
        when (this[end - 1]) {
            '.', ',', ';', ':', '!', '?', '\'' -> Unit
            ')' -> if (extraParens-- <= 0) break
            ']' -> if (extraBrackets-- <= 0) break
            else -> break
        }
        end--
    }
    return substring(0, end)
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
