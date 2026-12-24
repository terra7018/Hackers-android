package com.terra7018.hackers

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import org.jsoup.HttpStatusException
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.safety.Safelist
import java.io.IOException
import java.io.UncheckedIOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant

const val HN = "https://news.ycombinator.com"

enum class Category(val label: String, val path: String?) {
    TOP("Top", "news"), NEW("New", "newest"), BEST("Best", "best"),
    ASK("Ask", "ask"), SHOW("Show", "show"), JOBS("Jobs", "jobs"),
    ACTIVE("Active", "active"), POOL("Pool", "pool"), BOOKMARKS("Bookmarks", null),
}

data class Story(
    val id: Long,
    val title: String,
    val articleUrl: String?,
    val domain: String?,
    val author: String?,
    val score: Int?,
    val commentCount: Int?,
    val age: String?,
) {
    val discussionUrl get() = "$HN/item?id=$id"
}

data class Comment(val id: Long, val depth: Int, val author: String?, val age: String?, val bodyHtml: String)
data class CommentRow(val comment: Comment, val replyCount: Int, val collapsed: Boolean)
data class FeedPage(val stories: List<Story>, val nextUrl: String?)
data class DiscussionPage(
    val story: Story?,
    val bodyHtml: String?,
    val comments: List<Comment>,
    val nextUrl: String?,
)
data class SearchPage(val stories: List<Story>, val nextPage: Int?)

interface NewsSource {
    suspend fun feed(url: String): FeedPage
    suspend fun discussion(url: String): DiscussionPage
    suspend fun search(query: String, newest: Boolean, page: Int, author: String? = null): SearchPage
}

private val discussionBackoffMillis = listOf(400L, 1_000L)
private val transientStatuses = setOf(408, 500, 502, 503, 504)

private fun download(url: String): String = Jsoup.connect(url)
    .userAgent("HackersAndroid/1.0")
    .timeout(15_000)
    .ignoreContentType(true)
    .execute()
    .body()

// SocketException covers lost connections and ConnectException / NoRouteToHostException.
private fun isTransient(error: Throwable) = when (error) {
    is HttpStatusException -> error.statusCode in transientStatuses
    is SocketTimeoutException, is SocketException, is UnknownHostException -> true
    else -> false
}

class HackerNews(
    private val fetch: (String) -> String = ::download,
    private val now: () -> Instant = Instant::now,
    private val pause: suspend (Long) -> Unit = { delay(it) },
) : NewsSource, ProfileSource {
    override suspend fun feed(url: String) = withContext(Dispatchers.IO) {
        requireHackerNewsUrl(url)
        parseFeed(fetch(url), url).also {
            if (it.stories.isEmpty()) throw IOException("Hacker News did not return stories.")
        }
    }

    override suspend fun discussion(url: String) = withContext(Dispatchers.IO) {
        requireHackerNewsUrl(url)
        parseDiscussion(fetchRetryingTransientErrors(url), url).also {
            if (it.story == null && it.comments.isEmpty()) throw IOException("Discussion unavailable.")
        }
    }

    override suspend fun search(query: String, newest: Boolean, page: Int, author: String?) =
        withContext(Dispatchers.IO) {
            require(author == null || isValidSearchAuthor(author))
            val endpoint = if (newest) "search_by_date" else "search"
            val tags = if (author == null) "story" else "story,author_$author"
            val encodedTags = URLEncoder.encode(tags, StandardCharsets.UTF_8.name())
            val encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
            parseSearch(fetch("https://hn.algolia.com/api/v1/$endpoint?tags=$encodedTags&query=$encodedQuery&page=$page"))
        }

    override suspend fun publicProfile(username: String) = withContext(Dispatchers.IO) {
        parsePublicProfile(fetch(profileUrl(username)))
    }

    override suspend fun profilePosts(username: String, sort: ProfilePostSort, page: Int) =
        withContext(Dispatchers.IO) {
            val endpoint = if (sort == ProfilePostSort.NEWEST) "search_by_date" else "search"
            val json = fetch(profileHistoryUrl(endpoint, "story", username, page))
            val receivedAt = now()
            parseSearch(json) { relativePostAge(it, receivedAt) }.let {
                it.copy(stories = it.stories.filter { story -> story.author == username && story.id > 0 })
            }
        }

    override suspend fun profileComments(username: String, page: Int) = withContext(Dispatchers.IO) {
        parseProfileComments(fetch(profileHistoryUrl("search_by_date", "comment", username, page)), username, now())
    }

    private suspend fun fetchRetryingTransientErrors(url: String): String {
        val backoff = discussionBackoffMillis.iterator()
        while (true) {
            coroutineContext.ensureActive()
            try {
                return fetch(url)
            } catch (error: IOException) {
                if (!isTransient(error) || !backoff.hasNext()) throw error
                pause(backoff.next())
            } catch (error: UncheckedIOException) {
                // Jsoup wraps failures while reading the response body.
                val cause = error.cause ?: throw error
                if (!isTransient(cause) || !backoff.hasNext()) throw cause
                pause(backoff.next())
            }
        }
    }

    private fun requireHackerNewsUrl(url: String) {
        require(isHackerNewsUrl(url))
    }
}

private fun isHackerNewsUrl(url: String) = runCatching {
    val uri = URI(url)
    uri.scheme == "https" && uri.host == "news.ycombinator.com" &&
        uri.userInfo == null && uri.port in setOf(-1, 443)
}.getOrDefault(false)

fun itemId(url: String): Long? = if (isHackerNewsUrl(url)) {
    val uri = URI(url)
    if (uri.path != "/item") null else uri.rawQuery?.split('&')
        ?.firstOrNull { it.startsWith("id=") }?.substringAfter('=')
        ?.toLongOrNull()?.takeIf { it > 0 }
} else null

private fun webUrl(url: String): String? = runCatching {
    val uri = URI(url)
    url.takeIf { !uri.host.isNullOrEmpty() && uri.scheme in setOf("http", "https") }
}.getOrNull()

private fun domainOf(url: String?): String? = url?.let { URI(it).host.removePrefix("www.") }
private fun number(text: String?) = text?.substringBefore(' ')?.toIntOrNull()
private fun Element.selectedText(selector: String) = selectFirst(selector)?.text()?.takeIf { it.isNotBlank() }

private fun storyFrom(row: Element): Story? {
    val id = row.id().toLongOrNull() ?: return null
    val title = row.selectFirst(".titleline > a") ?: return null
    val url = webUrl(title.absUrl("href"))?.takeUnless { itemId(it) == id }
    val metadata = row.nextElementSibling()?.selectFirst(".subtext")
    val comments = metadata?.select("a[href^=item]").orEmpty().firstOrNull {
        it.text().endsWith("comment") || it.text().endsWith("comments") || it.text() == "discuss"
    }
    return Story(
        id, title.text(), url, row.selectedText(".sitestr") ?: domainOf(url),
        metadata?.selectedText("a[href^=user]"), number(metadata?.selectedText(".score")),
        if (comments?.text() == "discuss") 0 else number(comments?.text()),
        metadata?.selectedText(".age"),
    )
}

private fun Document.nextPage() = selectFirst("a.morelink")?.absUrl("href")?.takeIf(::isHackerNewsUrl)

fun parseFeed(html: String, url: String = HN): FeedPage {
    val document = Jsoup.parse(html, url)
    return FeedPage(document.select("tr.athing:has(.titleline)").mapNotNull(::storyFrom), document.nextPage())
}

private val textMarkup = Safelist.none()
    .addTags("a", "p", "br", "i", "em", "b", "strong", "pre", "code", "blockquote")
    .addAttributes("a", "href")
    .addProtocols("a", "href", "http", "https")

internal fun Element.cleanedBody(): String {
    val copy = clone()
    copy.select(".reply").remove()
    return Jsoup.clean(copy.html(), baseUri(), textMarkup, Document.OutputSettings().prettyPrint(false)).trim()
}

private fun commentFrom(row: Element): Comment? {
    val id = row.id().toLongOrNull() ?: return null
    val indent = row.selectFirst(".ind")
    val depth = indent?.attr("indent")?.toIntOrNull()
        ?: (indent?.selectFirst("img")?.attr("width")?.toIntOrNull() ?: 0) / 40
    val body = row.selectFirst(".commtext") ?: row.selectFirst(".comment")
    return Comment(id, depth.coerceAtLeast(0), row.selectedText(".comhead a[href^=user]"),
        row.selectedText(".comhead .age"), body?.cleanedBody().orEmpty())
}

fun parseDiscussion(html: String, url: String = HN): DiscussionPage {
    val document = Jsoup.parse(html, url)
    val story = document.selectFirst(".fatitem tr.athing:has(.titleline)")?.let(::storyFrom)
    val target = document.selectFirst(".fatitem tr.athing:has(.comment)")?.let(::commentFrom)
    val replies = document.select("tr.comtr").mapNotNull(::commentFrom)
    val comments = if (target == null) replies
    else listOf(target.copy(depth = 0)) + replies.map { it.copy(depth = it.depth + 1) }
    val body = document.selectFirst(".fatitem .toptext")?.cleanedBody()?.takeIf { it.isNotBlank() }
    return DiscussionPage(story, body, comments, document.nextPage())
}

internal fun JsonObject.text(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.asString

fun parseSearch(
    json: String,
    age: (String?) -> String? = { it?.substringBefore('T') },
): SearchPage {
    val result = JsonParser.parseString(json).asJsonObject
    val hits = result.getAsJsonArray("hits").mapNotNull {
        val hit = it.asJsonObject
        val id = hit.text("objectID")?.toLongOrNull() ?: return@mapNotNull null
        val title = hit.text("title")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
        val url = hit.text("url")?.let(::webUrl)?.takeUnless { itemId(it) == id }
        Story(
            id, title, url, domainOf(url), hit.text("author"), hit.text("points")?.toIntOrNull(),
            hit.text("num_comments")?.toIntOrNull(), age(hit.text("created_at")),
        )
    }
    val next = result.get("page").asInt + 1
    return SearchPage(hits, next.takeIf { it < result.get("nbPages").asInt })
}

internal fun revealComment(comments: List<Comment>, collapsed: Set<Long>, targetId: Long): Set<Long> {
    val targetIndex = comments.indexOfFirst { it.id == targetId }
    if (targetIndex < 0 || collapsed.isEmpty()) return collapsed
    val path = mutableSetOf(targetId)
    var depth = comments[targetIndex].depth
    for (index in targetIndex - 1 downTo 0) {
        if (depth == 0) break
        val comment = comments[index]
        if (comment.depth < depth) {
            path.add(comment.id)
            depth = comment.depth
        }
    }
    return collapsed - path
}

fun projectComments(comments: List<Comment>, collapsed: Set<Long>): List<CommentRow> {
    val descendants = IntArray(comments.size)
    val parents = ArrayDeque<Int>()
    comments.forEachIndexed { index, comment ->
        while (parents.isNotEmpty() && comments[parents.last()].depth >= comment.depth) {
            val parent = parents.removeLast()
            descendants[parent] = index - parent - 1
        }
        parents.addLast(index)
    }
    for (parent in parents) descendants[parent] = comments.lastIndex - parent

    return buildList {
        var index = 0
        while (index < comments.size) {
            val comment = comments[index]
            val hidden = comment.id in collapsed
            add(CommentRow(comment, descendants[index], hidden))
            index += if (hidden) descendants[index] + 1 else 1
        }
    }
}
