package com.terra7018.hackers

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.jsoup.HttpStatusException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.io.UncheckedIOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class HackerNewsTest {
    @Test
    fun parsesStoriesWithoutScoresAndPreservesTheNextPage() {
        val page = parseFeed(
            """
            <table>
              <tr class="athing submission" id="24"><td><span class="titleline">
                <a href="item?id=24">Ask HN: A &amp; B</a></span></td></tr>
              <tr><td class="subtext"><span class="score">14 points</span>
                by <a href="user?id=alice">alice</a> <span class="age">2 hours ago</span>
                <a href="item?id=24">5&nbsp;comments</a></td></tr>
              <tr class="athing submission" id="25"><td><span class="titleline">
                <a href="https://example.org/jobs">Engineer</a></span></td></tr>
              <tr><td class="subtext"><span class="age">3 hours ago</span></td></tr>
              <tr><td><a class="morelink" href="jobs?next=25">More</a></td></tr>
            </table>
            """,
        )
        val (ask, job) = page.stories
        assertEquals("Ask HN: A & B", ask.title)
        assertNull(ask.articleUrl)
        assertEquals(14, ask.score)
        assertEquals(5, ask.commentCount)
        assertEquals("https://example.org/jobs", job.articleUrl)
        assertNull(job.score)
        assertEquals("https://news.ycombinator.com/jobs?next=25", page.nextUrl)
    }

    @Test
    fun poolCategoryFollowsActiveAndUsesNextCursorPagination() {
        val feeds = Category.entries.filter { it.path != null }
        val activeIndex = feeds.indexOf(Category.ACTIVE)
        assertTrue(activeIndex >= 0)
        assertEquals(Category.POOL, feeds[activeIndex + 1])
        assertEquals("Pool", Category.POOL.label)
        assertEquals("pool", Category.POOL.path)

        val page1Html = """
            <table>
              <tr class="athing submission" id="123"><td><span class="titleline">
                <a href="https://example.org/pool-1">Pool Story 1</a></span></td></tr>
              <tr><td class="subtext"><span class="score">42 points</span>
                by <a href="user?id=alice">alice</a> <span class="age">1 hour ago</span>
                <a href="item?id=123">7&nbsp;comments</a></td></tr>
              <tr><td><a class="morelink" href="pool?next=123&amp;n=31">More</a></td></tr>
            </table>
        """
        val page2Html = """
            <table>
              <tr class="athing submission" id="123"><td><span class="titleline">
                <a href="https://example.org/pool-1">Pool Story 1</a></span></td></tr>
              <tr><td class="subtext"><span class="score">42 points</span></td></tr>
              <tr class="athing submission" id="124"><td><span class="titleline">
                <a href="https://example.org/pool-2">Pool Story 2</a></span></td></tr>
              <tr><td class="subtext"><span class="score">18 points</span></td></tr>
            </table>
        """
        val network = ScriptedFetch(page1Html, page2Html)
        val first = runBlocking { network.source().feed("$HN/${Category.POOL.path}") }
        assertEquals(listOf(123L), first.stories.map(Story::id))
        assertEquals("$HN/pool?next=123&n=31", first.nextUrl)

        val second = runBlocking { network.source().feed(first.nextUrl!!) }
        assertEquals(listOf(123L, 124L), second.stories.map(Story::id))
        assertNull(second.nextUrl)
        assertEquals(listOf("$HN/pool", "$HN/pool?next=123&n=31"), network.requests)
    }

    @Test
    fun collapsingNestedThreadsDoesNotHideSiblingsOrLoseChildState() {
        val rows = listOf(1 to 0, 2 to 1, 3 to 2, 4 to 1, 5 to 0)
            .map { (id, depth) -> Comment(id.toLong(), depth, "user", "now", "Body") }
        assertEquals(listOf(1L, 5L), projectComments(rows, setOf(1, 2)).map { it.comment.id })
        assertEquals(listOf(1L, 2L, 4L, 5L), projectComments(rows, setOf(2)).map { it.comment.id })
        assertEquals(listOf(3, 1, 0, 0, 0), projectComments(rows, emptySet()).map { it.replyCount })
    }

    @Test
    fun parsesThreadMarkupAndKeepsDeletedParentsForIndentation() {
        val page = parseDiscussion(
            """
            <table class="fatitem"><tr class="athing submission" id="24"><td>
              <span class="titleline"><a href="item?id=24">Ask HN</a></span></td></tr>
              <tr><td class="subtext"></td></tr>
              <tr><td><div class="toptext">Story &amp; text</div></td></tr>
            </table>
            <table><tr class="athing comtr" id="31"><td><table><tr>
              <td class="ind" indent="0"><img width="0"></td>
              <td><div class="comment">[deleted]</div></td>
            </tr></table></td></tr>
            <tr class="athing comtr" id="32"><td><table><tr>
              <td class="ind" indent="1"><img width="40"></td>
              <td><span class="comhead"><a href="user?id=alice">alice</a></span>
                <div class="commtext">Read <a href="https://example.org">this</a>
                  <div class="reply"><a href="reply?id=32">reply</a></div>
                </div></td>
            </tr></table></td></tr></table>
            """,
        )
        assertEquals("Story &amp; text", page.bodyHtml)
        assertEquals("[deleted]", page.comments.first().bodyHtml)
        assertEquals(1, page.comments.last().depth)
        assertEquals("""Read <a href="https://example.org">this</a>""", page.comments.last().bodyHtml)
    }

    @Test
    fun parsesTheTargetOfAStandaloneCommentLinkWithOrWithoutReplies() {
        val target = """
            <table class="fatitem"><tr class="athing" id="31">
              <td class="ind"></td>
              <td><span class="comhead"><a href="user?id=alice">alice</a></span>
                <div class="comment"><div class="commtext">Target comment</div></div>
              </td></tr></table>
        """
        val replies = """
            <table><tr class="athing comtr" id="32"><td><table><tr>
              <td class="ind" indent="0"><img width="0"></td>
              <td><div class="commtext">Reply</div></td>
            </tr></table></td></tr></table>
        """
        val page = parseDiscussion(target)
        assertNull(page.story)
        assertEquals(listOf(Comment(31, 0, "alice", null, "Target comment")), page.comments)

        val thread = parseDiscussion(target + replies)
        assertEquals(listOf(31L to 0, 32L to 1), thread.comments.map { it.id to it.depth })
        assertEquals(listOf(31L), projectComments(thread.comments, setOf(31L)).map { it.comment.id })
    }

    @Test
    fun searchSkipsIncompleteHitsAndDoesNotOfferASeparatePageAfterTheLast() {
        val page = parseSearch(
            """{"hits":[{"objectID":"120","title":"Android","points":12,"created_at":"2025-02-10T10:00:00Z"},
              {"objectID":"121","title":null}],"page":0,"nbPages":1}""",
        )
        assertEquals(listOf(120L), page.stories.map { it.id })
        assertEquals("2025-02-10", page.stories.single().age)
        assertNull(page.nextPage)
    }

    private val threadUrl = "$HN/item?id=7"
    private val threadHtml = """
        <table class="fatitem"><tr class="athing" id="7"><td><span class="titleline">
          <a href="https://example.org">Retried story</a></span></td></tr></table>
        <table><tr class="athing comtr" id="8"><td><span class="comhead">
          <a href="user?id=bob">bob</a></span><div class="commtext">Hello</div></td></tr></table>
        <a class="morelink" href="item?id=7&amp;p=2">More</a>
    """

    private class ScriptedFetch(vararg responses: Any) {
        private val pending = ArrayDeque(responses.toList())
        val requests = mutableListOf<String>()
        val pauses = mutableListOf<Long>()

        fun fetch(url: String): String {
            requests += url
            return when (val next = pending.removeFirst()) {
                is Int -> throw HttpStatusException("HTTP error fetching URL", next, url)
                is IOException -> throw next
                is UncheckedIOException -> throw next
                else -> next as String
            }
        }

        fun source() = HackerNews(::fetch) { pauses += it }
    }

    private fun failure(block: suspend () -> Unit): Throwable {
        try {
            runBlocking { block() }
        } catch (error: Throwable) {
            return error
        }
        fail("Expected the request to fail")
        throw AssertionError()
    }

    @Test
    fun transientServerErrorsRecoverWithShortBackoff() {
        for (status in listOf(408, 500, 502, 503, 504)) {
            val network = ScriptedFetch(status, threadHtml)
            val page = runBlocking { network.source().discussion(threadUrl) }
            assertEquals("Retried story", page.story?.title)
            assertEquals(listOf(threadUrl, threadUrl), network.requests)
            assertEquals(listOf(400L), network.pauses)
        }
    }

    @Test
    fun transientNetworkErrorsRecover() {
        val errors = listOf(
            SocketTimeoutException("timeout"), SocketException("Connection reset"),
            ConnectException("Connection refused"), UnknownHostException("news.ycombinator.com"),
            UncheckedIOException(SocketTimeoutException("Read timed out")),
        )
        for (error in errors) {
            val network = ScriptedFetch(error, threadHtml)
            assertEquals(1, runBlocking { network.source().discussion(threadUrl) }.comments.size)
            assertEquals(2, network.requests.size)
        }
    }

    @Test
    fun persistentOutageGivesUpAfterTheThirdAttempt() {
        val network = ScriptedFetch(503, 503, 503, threadHtml)
        val error = failure { network.source().discussion(threadUrl) }
        assertTrue(error is HttpStatusException && error.statusCode == 503)
        assertEquals(3, network.requests.size)
        assertEquals(listOf(400L, 1_000L), network.pauses)
    }

    @Test
    fun permanentFailuresAreNotRetried() {
        val failures = listOf<Any>(
            404, 403, SSLHandshakeException("bad cert"), IOException("Stream closed"),
            UncheckedIOException(IOException("Mark invalid")),
        )
        for (response in failures) {
            val network = ScriptedFetch(response, threadHtml)
            failure { network.source().discussion(threadUrl) }
            assertEquals(1, network.requests.size)
            assertTrue(network.pauses.isEmpty())
        }
    }

    @Test
    fun unavailableDiscussionIsNotRefetched() {
        val network = ScriptedFetch("<html></html>", threadHtml)
        val error = failure { network.source().discussion(threadUrl) }
        assertEquals("Discussion unavailable.", error.message)
        assertEquals(1, network.requests.size)
    }

    @Test
    fun loadMorePageRetriesOnlyThatPage() {
        val pageTwo = "$HN/item?id=7&p=2"
        val network = ScriptedFetch(SocketException("Connection reset"), threadHtml.replace("id=\"8\"", "id=\"9\""))
        val page = runBlocking { network.source().discussion(pageTwo) }
        assertEquals(listOf(9L), page.comments.map { it.id })
        assertEquals(listOf(pageTwo, pageTwo), network.requests)
    }

    @Test
    fun cancellationDuringBackoffStopsRetrying() {
        val requests = mutableListOf<String>()
        val backingOff = CompletableDeferred<Unit>()
        val source = HackerNews({ requests += it; throw SocketTimeoutException("timeout") }) {
            backingOff.complete(Unit)
            delay(it)
        }
        val error = failure {
            runBlocking {
                val load = async { source.discussion(threadUrl) }
                backingOff.await()
                load.cancel()
                load.await()
            }
        }
        assertTrue(error is CancellationException)
        assertEquals(1, requests.size)
    }

    @Test
    fun nonHackerNewsUrlsAreRejectedWithoutFetching() {
        val network = ScriptedFetch(threadHtml)
        val error = failure { network.source().discussion("https://example.org/item?id=7") }
        assertTrue(error is IllegalArgumentException)
        assertTrue(network.requests.isEmpty())
    }
}
