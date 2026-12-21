package com.terra7018.hackers

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class ProfileTab(val label: String) { POSTS("Posts"), COMMENTS("Comments") }

class ProfileViewModel(
    val username: String,
    private val source: ProfileSource,
    scope: CoroutineScope,
) {
    private val job = Job(scope.coroutineContext[Job])
    private val profileScope = CoroutineScope(scope.coroutineContext + job)
    private val postHistories = ProfilePostSort.entries.associateWith { order ->
        ProfileHistory(profileScope, Story::id) { number ->
            source.profilePosts(username, order, number).let { Page(it.stories, it.nextPage) }
        }
    }
    val comments = ProfileHistory(profileScope, ProfileComment::id) { number ->
        source.profileComments(username, number).let { Page(it.comments, it.nextPage) }
    }
    val posts get() = postHistories.getValue(sort)
    var profile by mutableStateOf<PublicProfile?>(null)
        private set
    var profileLoading by mutableStateOf(false)
        private set
    var profileError by mutableStateOf(false)
        private set
    var tab by mutableStateOf(ProfileTab.POSTS)
        private set
    var sort by mutableStateOf(ProfilePostSort.NEWEST)
        private set
    private var summaryJob: Job? = null

    init {
        loadProfile()
        posts.ensureLoaded()
    }

    fun selectTab(tab: ProfileTab) {
        this.tab = tab
        if (tab == ProfileTab.POSTS) posts.ensureLoaded() else comments.ensureLoaded()
    }

    fun selectSort(sort: ProfilePostSort) {
        this.sort = sort
        posts.ensureLoaded()
    }

    fun loadProfile() {
        summaryJob?.cancel()
        profileLoading = true
        profileError = false
        summaryJob = profileScope.launch {
            try {
                profile = source.publicProfile(username)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                profileError = true
            }
            profileLoading = false
        }
    }

    fun refresh() {
        loadProfile()
        if (tab == ProfileTab.POSTS) loadPosts(false) else loadComments(false)
    }

    fun loadPosts(append: Boolean) = posts.load(append)
    fun loadComments(append: Boolean) = comments.load(append)
    fun close() = job.cancel()
}

class ProfileHistory<T>(
    private val scope: CoroutineScope,
    private val id: (T) -> Long,
    private val fetch: suspend (Int) -> Page<T, Int>,
) {
    val scrollState = LazyListState()
    var page by mutableStateOf(Page<T, Int>())
        private set
    private var requested = false
    private var request: Job? = null

    fun ensureLoaded() {
        if (!requested) load(false)
    }

    fun load(append: Boolean) {
        val previous = page
        val number = if (append) previous.next ?: return else 0
        if (append && (previous.loading || previous.refreshing)) return
        requested = true
        request?.cancel()
        val refreshing = !append && previous.items.isNotEmpty()
        page = previous.copy(loading = !refreshing, refreshing = refreshing, error = false, refreshError = false)
        request = scope.launch {
            try {
                val result = fetch(number)
                val items = if (append) previous.items + result.items else result.items
                page = result.copy(items = items.distinctBy(id))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                page = previous.copy(loading = false, refreshing = false, error = !refreshing, refreshError = refreshing)
            }
        }
    }
}
