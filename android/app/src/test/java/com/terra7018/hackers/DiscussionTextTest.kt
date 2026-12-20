package com.terra7018.hackers

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Test

class DiscussionTextTest {
    @Test
    fun submissionLinksDecodeEntitiesAndKeepFormattingQueryFragmentsAndPunctuation() {
        val html = "🙂 <i>https:&#x2F;&#x2F;example.com/a?x=1&amp;y=2#part</i>." +
            "<p>(http://example.org/wiki/Example_(term))."
        val linked = Jsoup.parseBodyFragment(linkSubmissionUrls(html))
        val original = Jsoup.parseBodyFragment(html)
        val links = linked.select("a")

        assertEquals(
            listOf("https://example.com/a?x=1&y=2#part", "http://example.org/wiki/Example_(term)"),
            links.map { it.attr("href") },
        )
        assertEquals(links.map { it.attr("href") }, links.map { it.text() })
        assertEquals(links[0], linked.selectFirst("i > a"))
        assertEquals(".", linked.selectFirst("i")?.nextSibling()?.outerHtml())
        assertEquals(").", links[1].nextSibling()?.outerHtml())
        assertEquals(original.body().wholeText(), linked.body().wholeText())
    }

    @Test
    fun submissionLinksStopAtFullWidthPunctuationEvenWithoutWhitespace() {
        val url = "https://example.com"
        for (punctuation in "。、，．！？：；」』）") {
            for (suffix in listOf("$punctuation", "${punctuation}次の文")) {
                val html = "$url$suffix"
                val body = Jsoup.parseBodyFragment(linkSubmissionUrls(html)).body()
                val link = body.select("a").single()

                assertEquals(html, body.wholeText())
                assertEquals(url, link.attr("href"))
                assertEquals(url, link.text())
                assertEquals(suffix, link.nextSibling()?.outerHtml())
            }
        }
        val asciiLink = Jsoup.parseBodyFragment(linkSubmissionUrls("$url!")).select("a").single()
        assertEquals(url, asciiLink.attr("href"))
        assertEquals("!", asciiLink.nextSibling()?.outerHtml())
    }

    @Test
    fun submissionLinksSkipAnchorsCodePreAndNonWebText() {
        val html = "<a href='https://news.ycombinator.com/item?id=42'><i>https://example.com/label</i></a>" +
            "<a>https://example.com/no-href</a> <code>https://example.com/inline</code>" +
            "<pre>https://example.com/block <code>https://example.com/nested</code></pre>" +
            " user@example.com ftp://example.com/file www.example.org https://example.com/outside."
        val linked = Jsoup.parseBodyFragment(linkSubmissionUrls(html))
        assertEquals(
            listOf("https://news.ycombinator.com/item?id=42", "https://example.com/outside"),
            linked.select("a[href]").map { it.attr("href") },
        )
        assertEquals("https://example.com/no-href", linked.select("a:not([href])").single().text())
    }

    @Test
    fun submissionTextWithoutWebLinksKeepsItsOriginalMarkup() {
        val html = "<i>user@example.com</i><p>www.example.com https://."
        assertEquals(html, linkSubmissionUrls(html))
        assertEquals("", linkSubmissionUrls(""))
    }
}
