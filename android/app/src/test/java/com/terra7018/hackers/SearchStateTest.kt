package com.terra7018.hackers

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

class SearchStateTest {
    @Test
    fun authorOnlySearchKeepsCaseAcrossPaginationAndSortAndClearsToIdle() = withSearch { model, source, state ->
        assertEquals(emptyList<Request>(), source.requests)
        assertTrue(model.updateAuthor("  Some_One-2\n"))
        assertEquals("Some_One-2", model.author)
        assertEquals("Some_One-2", state.get<String>("searchAuthor"))
        assertEquals(Request("", false, 0, "Some_One-2"), source.requests.last())
        model.load(append = true)
        assertEquals(Request("", false, 1, "Some_One-2"), source.requests.last())
        assertEquals(listOf(1L, 2L), model.results.items.map(Story::id))
        assertNull(model.results.next)
        model.updateSort(true)
        assertEquals(Request("", true, 0, "Some_One-2"), source.requests.last())
        assertEquals(listOf(1L), model.results.items.map(Story::id))
        assertTrue(model.updateAuthor(null))
        assertNull(model.author)
        assertNull(state.get<String>("searchAuthor"))
        assertEquals(Page<Story, Int>(), model.results)
        assertEquals(3, source.requests.size)
    }

    @Test
    fun restoredKeywordAndAuthorCombineAndClearingAuthorRetainsKeywordAndSort() = withSearch(
        SavedStateHandle(mapOf("searchQuery" to "  terminal ", "searchAuthor" to "Alice", "newestFirst" to true)),
    ) { model, source, _ ->
        assertEquals(listOf(Request("terminal", true, 0, "Alice")), source.requests)
        assertTrue(model.updateAuthor(" Alice "))
        assertFalse(model.updateAuthor(" "))
        assertFalse(model.updateAuthor("Alice,comment"))
        assertEquals("Alice", model.author)
        assertEquals(1, source.requests.size)
        model.updateAuthor(null)
        assertEquals(Request("terminal", true, 0, null), source.requests.last())
    }

    @Test
    fun failedAuthorPagePreservesResultsAndCanRetry() = withSearch { model, source, _ ->
        model.updateAuthor("Alice")
        source.fail = true
        model.load(append = true)
        assertTrue(model.results.error)
        assertFalse(model.results.loading)
        assertEquals(listOf(1L), model.results.items.map(Story::id))
        assertEquals(1, model.results.next)
        source.fail = false
        model.load(append = true)
        assertFalse(model.results.error)
        assertEquals(Request("", false, 1, "Alice"), source.requests.last())
    }

    @Test
    fun changingAuthorDiscardsLateResultsFromPreviousAuthor() = withSearch { model, source, _ ->
        model.updateAuthor("slow")
        assertTrue(model.results.loading)
        model.updateAuthor("fast")
        source.pending.resume(SearchPage(emptyList(), null))
        assertEquals("fast", model.results.items.single().author)
        assertEquals(1, model.results.next)
    }

    private fun withSearch(
        state: SavedStateHandle = SavedStateHandle(),
        test: (SearchState, Fixture, SavedStateHandle) -> Unit,
    ) {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val source = Fixture()
        try {
            test(SearchState(source, state, scope), source, state)
        } finally {
            scope.cancel()
        }
    }

    private data class Request(val query: String, val newest: Boolean, val page: Int, val author: String?)

    private class Fixture : NewsSource {
        val requests = mutableListOf<Request>()
        var fail = false
        lateinit var pending: Continuation<SearchPage>

        override suspend fun feed(url: String) = error("Not used")
        override suspend fun discussion(url: String) = error("Not used")

        override suspend fun search(query: String, newest: Boolean, page: Int, author: String?): SearchPage {
            requests += Request(query, newest, page, author)
            if (fail) throw IOException("Offline")
            if (author == "slow") return suspendCoroutine { pending = it }
            val id = page + 1L
            return SearchPage(
                listOf(Story(id, "Story $id", null, null, author, null, null, null)),
                1.takeIf { page == 0 },
            )
        }
    }
}
