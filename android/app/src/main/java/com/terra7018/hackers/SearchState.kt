package com.terra7018.hackers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private val usernamePattern = Regex("(?:\\p{L}\\p{M}*+|\\p{N}|[-_])++")

internal fun isValidSearchAuthor(username: String) = usernamePattern.matches(username)

internal fun normalizeSearchAuthor(input: String): String? =
    input.trim().takeIf(::isValidSearchAuthor)

internal class SearchState(
    private val source: NewsSource,
    private val savedState: SavedStateHandle,
    private val scope: CoroutineScope,
) {
    var results by mutableStateOf(Page<Story, Int>())
        private set
    var query by mutableStateOf((savedState.get<Any>("searchQuery") as? String).orEmpty())
        private set
    var author by mutableStateOf((savedState.get<Any>("searchAuthor") as? String)?.let(::normalizeSearchAuthor))
        private set
    var newestFirst by mutableStateOf(savedState.get<Any>("newestFirst") as? Boolean ?: false)
        private set
    private var job: Job? = null

    init {
        if (query.isNotBlank() || author != null) load(append = false)
    }

    fun updateQuery(value: String) {
        val previous = query.trim()
        query = value
        savedState["searchQuery"] = value
        if (previous != value.trim()) load(append = false, debounce = true)
    }

    fun updateAuthor(input: String?): Boolean {
        val value = if (input == null) null else normalizeSearchAuthor(input) ?: return false
        if (author == value) return true
        author = value
        savedState["searchAuthor"] = value
        load(append = false)
        return true
    }

    fun updateSort(newest: Boolean) {
        if (newestFirst == newest) return
        newestFirst = newest
        savedState["newestFirst"] = newest
        load(append = false)
    }

    fun load(append: Boolean) = load(append, debounce = false)

    private fun load(append: Boolean, debounce: Boolean) {
        val previous = if (append) results else Page()
        val pageNumber = if (append) previous.next else 0
        if (pageNumber == null || (append && previous.loading)) return
        job?.cancel()
        val query = query.trim()
        val author = author
        val newest = newestFirst
        val hasSearch = query.isNotEmpty() || author != null
        results = previous.copy(loading = hasSearch, error = false)
        if (!hasSearch) return
        job = scope.launch {
            try {
                if (debounce) delay(300)
                val page = source.search(query, newest, pageNumber, author)
                ensureActive()
                results = Page((previous.items + page.stories).distinctBy(Story::id), page.nextPage)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                ensureActive()
                results = previous.copy(loading = false, error = true)
            }
        }
    }
}
