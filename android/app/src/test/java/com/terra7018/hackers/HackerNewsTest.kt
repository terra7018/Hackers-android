package com.terra7018.hackers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
}
