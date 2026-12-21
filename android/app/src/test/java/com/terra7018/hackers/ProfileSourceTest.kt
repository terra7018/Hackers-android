package com.terra7018.hackers

import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.URLDecoder
import java.time.Instant

class ProfileSourceTest {
    @Test
    fun parsesPublicFieldsAndSanitizesAbout() {
        val profile = parsePublicProfile("""
            <table>
              <tr class="athing"><td>user:</td><td><a href="user?id=alice">alice</a></td></tr>
              <tr><td>created:</td><td><span class="age"><a>October 9, 2006</a></span></td></tr>
              <tr><td>karma:</td><td>12345</td></tr>
              <tr><td>about:</td><td><p>Hello <i>world</i> <a href="item?id=7">link</a><script>bad()</script></p></td></tr>
            </table>
        """.trimIndent())
        assertEquals("alice", profile?.username)
        assertEquals("October 9, 2006", profile?.joined)
        assertEquals(12345, profile?.karma)
        val about = Jsoup.parseBodyFragment(checkNotNull(profile).aboutHtml)
        assertEquals("Hello world link", about.body().text())
        assertEquals("world", about.selectFirst("i")?.text())
        assertEquals("$HN/item?id=7", about.selectFirst("a")?.attr("href"))
        assertNull(about.selectFirst("script"))
        assertNull(parsePublicProfile("No such user."))
    }

    @Test
    fun fetchesAuthorFilteredPostsInBothOrdersAndPaginatesComments() = runBlocking {
        val requests = mutableListOf<String>()
        val source = HackerNews(fetch = { url ->
            requests.add(URLDecoder.decode(url, "UTF-8"))
            when {
                "tags=comment," in requests.last() -> """
                    {"page":2,"nbPages":3,"hits":[
                      {"objectID":"3","author":"alice","story_id":7,"story_title":"Original story",
                       "comment_text":"<p>Hello &amp; world</p><script>bad()</script>","created_at":"2026-01-01T00:00:00Z"},
                      {"objectID":"4","author":"alice","comment_text":null},
                      {"objectID":"5","author":"other","comment_text":"Other author"}]}
                    """
                else -> """
                    {"page":1,"nbPages":3,"hits":[
                      {"objectID":"7","author":"alice","title":"A story","points":11,"num_comments":5,
                       "created_at":"2026-01-03T00:00:00Z"},
                      {"objectID":"8","author":"other","title":"Other author"}]}
                    """
            }
        }, now = { Instant.parse("2026-01-03T01:00:00Z") })
        val newest = source.profilePosts("alice", ProfilePostSort.NEWEST, 1)
        val popular = source.profilePosts("alice", ProfilePostSort.POPULAR, 1)
        val comments = source.profileComments("alice", 2)
        assertEquals(listOf(
            "https://hn.algolia.com/api/v1/search_by_date?tags=story,author_alice&page=1&hitsPerPage=20",
            "https://hn.algolia.com/api/v1/search?tags=story,author_alice&page=1&hitsPerPage=20",
            "https://hn.algolia.com/api/v1/search_by_date?tags=comment,author_alice&page=2&hitsPerPage=20",
        ), requests)
        assertEquals(newest, popular)
        assertEquals(2, newest.nextPage)
        assertEquals(7L, newest.stories.single().id)
        assertEquals("1 hour ago", newest.stories.single().age)
        assertNull(comments.nextPage)
        val comment = comments.comments.single()
        assertEquals(3L, comment.id)
        assertEquals(7L, comment.storyId)
        assertEquals("Original story", comment.storyTitle)
        assertEquals("2 days ago", comment.age)
        assertFalse(comment.bodyHtml.contains("bad()"))
    }
}
