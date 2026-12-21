package com.terra7018.hackers

import com.google.gson.JsonParser
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant

data class PublicProfile(val username: String, val aboutHtml: String, val karma: Int?, val joined: String?)

enum class ProfilePostSort(val label: String) { NEWEST("Newest"), POPULAR("Popular") }

data class ProfileComment(
    val id: Long,
    val storyId: Long?,
    val storyTitle: String?,
    val bodyHtml: String,
    val age: String?,
)

data class ProfileCommentsPage(val comments: List<ProfileComment>, val nextPage: Int?)

interface ProfileSource {
    suspend fun publicProfile(username: String): PublicProfile?
    suspend fun profilePosts(username: String, sort: ProfilePostSort, page: Int): SearchPage
    suspend fun profileComments(username: String, page: Int): ProfileCommentsPage
}

private fun encode(value: String) = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

fun profileUrl(username: String) = "$HN/user?id=${encode(username)}"

internal fun profileHistoryUrl(endpoint: String, kind: String, username: String, page: Int): String {
    require(username.matches(Regex("[A-Za-z0-9_-]+")))
    val tags = encode("$kind,author_$username")
    return "https://hn.algolia.com/api/v1/$endpoint?tags=$tags&page=$page&hitsPerPage=20"
}

internal fun parsePublicProfile(html: String): PublicProfile? {
    val document = Jsoup.parse(html, HN)
    val userCell = document.selectFirst("td:matchesOwn(^user:$) + td") ?: return null
    val username = userCell.text().takeIf(String::isNotBlank) ?: return null
    val fields = userCell.parent()?.parent()?.children().orEmpty().associate { row ->
        val cells = row.children()
        cells.firstOrNull()?.text() to cells.getOrNull(1)
    }
    return PublicProfile(
        username = username,
        aboutHtml = fields["about:"]?.cleanedBody().orEmpty(),
        karma = fields["karma:"]?.text()?.toIntOrNull(),
        joined = fields["created:"]?.text()?.takeIf(String::isNotBlank),
    )
}

internal fun parseProfileComments(json: String, username: String, now: Instant): ProfileCommentsPage {
    val result = JsonParser.parseString(json).asJsonObject
    val comments = result.getAsJsonArray("hits").mapNotNull {
        val hit = it.asJsonObject
        if (hit.text("author") != username) return@mapNotNull null
        val id = hit.text("objectID")?.toLongOrNull()?.takeIf { id -> id > 0 } ?: return@mapNotNull null
        val body = hit.text("comment_text")?.let {
            Jsoup.parseBodyFragment(it, HN).body().cleanedBody().takeIf(String::isNotBlank)
        } ?: return@mapNotNull null
        ProfileComment(
            id, hit.text("story_id")?.toLongOrNull()?.takeIf { it > 0 },
            hit.text("story_title")?.takeIf(String::isNotBlank), body,
            relativePostAge(hit.text("created_at"), now),
        )
    }
    val next = result.get("page").asInt + 1
    return ProfileCommentsPage(comments, next.takeIf { it < result.get("nbPages").asInt })
}
