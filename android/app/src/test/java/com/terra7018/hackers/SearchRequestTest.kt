package com.terra7018.hackers

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.net.URI
import java.net.URLDecoder

class SearchRequestTest {
    @Test
    fun normalizesWhitespaceWithoutChangingSpellingAndRejectsNonUsernameCharacters() {
        assertEquals("Some_One-2", normalizeSearchAuthor(" \tSome_One-2\n "))
        assertEquals("JoséⅢ", normalizeSearchAuthor("JoséⅢ"))
        for (value in listOf("", " ", "two names", "@pg", "pg,comment", "pg%2C", "a&b", "🙂")) {
            assertNull(value, normalizeSearchAuthor(value))
        }
        assertNull(normalizeSearchAuthor("a".repeat(6000) + ","))
    }

    @Test
    fun actualRequestsUseStoryTagsAndKeepEndpointQueryAndPage() {
        val requests = mutableListOf<URI>()
        val source = HackerNews(fetch = { requests += URI(it); """{"hits":[],"page":0,"nbPages":0}""" })
        runBlocking {
            source.search("c++ basics", false, 0)
            source.search("", true, 2, author = "Some_One-2")
        }
        assertEquals("/api/v1/search", requests[0].path)
        assertEquals(mapOf("tags" to "story", "query" to "c++ basics", "page" to "0"), requests[0].params())
        assertEquals("/api/v1/search_by_date", requests[1].path)
        assertEquals(mapOf("tags" to "story,author_Some_One-2", "query" to "", "page" to "2"), requests[1].params())
    }

    @Test
    fun rejectsInvalidRawAuthorBeforeRequesting() {
        val source = HackerNews(fetch = { error("Unexpected request") })
        for (author in listOf("", " ", " pg ", "pg,comment")) {
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { source.search("swift", false, 0, author) }
            }
        }
    }

    private fun URI.params() = rawQuery.split("&").associate {
        it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), "UTF-8")
    }
}
