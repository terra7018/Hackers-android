package com.terra7018.hackers

import android.content.SharedPreferences
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

data class UserSettings(
    val bookmarks: List<Story> = emptyList(),
    val readStories: Set<Long> = emptySet(),
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val compact: Boolean = false,
    val externalBrowser: Boolean = false,
    val rememberCategory: Boolean = true,
    val dimRead: Boolean = true,
    val lastCategory: Category = Category.TOP,
)

class UserStore(private val preferences: SharedPreferences) {
    private val gson = Gson()
    private val settingsType = object : TypeToken<UserSettings>() {}.type
    private val current = mutableStateOf(
        runCatching {
            gson.fromJson<UserSettings>(preferences.getString("settings", null), settingsType)
        }.getOrNull() ?: UserSettings(),
    )
    val settings: androidx.compose.runtime.State<UserSettings> get() = current

    fun update(transform: (UserSettings) -> UserSettings) {
        val updated = transform(current.value)
        if (updated == current.value) return
        current.value = updated
        preferences.edit().putString("settings", gson.toJson(updated)).apply()
    }
}

data class Page<T, K>(
    val items: List<T> = emptyList(),
    val next: K? = null,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: Boolean = false,
    val refreshError: Boolean = false,
)

data class DiscussionUi(
    val id: Long,
    val story: Story? = null,
    val bodyHtml: String? = null,
    val comments: Page<Comment, String> = Page(),
    val collapsed: Set<Long> = emptySet(),
    val scrollState: LazyListState = LazyListState(),
)

class HackersViewModel(private val source: NewsSource, val store: UserStore) : ViewModel() {
    var category by mutableStateOf(
        store.settings.value.takeIf { it.rememberCategory }?.lastCategory ?: Category.TOP,
    )
        private set
    private var feeds by mutableStateOf<Map<Category, Page<Story, String>>>(emptyMap())
    val feed: Page<Story, String> get() = feeds[category] ?: Page()
    var searchResults by mutableStateOf(Page<Story, Int>())
        private set
    var searchQuery by mutableStateOf("")
        private set
    var newestFirst by mutableStateOf(false)
        private set
    var discussion by mutableStateOf<DiscussionUi?>(null)
        private set
    private val feedJobs = mutableMapOf<Category, Job>()
    private var searchJob: Job? = null
    private var discussionJob: Job? = null
    private val previousDiscussions = ArrayDeque<DiscussionUi>()

    init {
        loadFeed()
    }

    fun selectCategory(selected: Category) {
        if (category == selected) return
        category = selected
        if (selected != Category.BOOKMARKS) store.update { it.copy(lastCategory = selected) }
        val cached = feeds[selected]
        if (selected.path != null && (cached == null || (cached.items.isEmpty() && !cached.loading))) {
            loadFeed()
        }
    }

    fun loadFeed(append: Boolean = false) {
        val target = category
        val existing = feeds[target] ?: Page()
        val url = if (append) existing.next else target.path?.let { "$HN/$it" }
        if (url == null) return
        if (append && (existing.loading || existing.refreshing)) return
        val isRefresh = !append && existing.items.isNotEmpty()
        val base = if (append || isRefresh) existing else Page()
        feedJobs[target]?.cancel()
        feeds = feeds + (target to base.copy(
            loading = !isRefresh,
            refreshing = isRefresh,
            error = false,
            refreshError = false,
        ))
        feedJobs[target] = viewModelScope.launch {
            try {
                val page = source.feed(url)
                val items = if (append) (base.items + page.stories).distinctBy(Story::id)
                else page.stories.distinctBy(Story::id)
                feeds = feeds + (target to Page(items, page.nextUrl))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                feeds = feeds + (target to base.copy(
                    loading = false,
                    refreshing = false,
                    error = !isRefresh,
                    refreshError = isRefresh,
                ))
            }
        }
    }

    fun search(query: String, newest: Boolean = newestFirst, append: Boolean = false) {
        val previous = if (append) searchResults else Page()
        val pageNumber = if (append) previous.next else 0
        if (append && (pageNumber == null || searchResults.loading)) return
        searchJob?.cancel()
        searchQuery = query.trim()
        newestFirst = newest
        searchResults = previous.copy(loading = searchQuery.isNotEmpty(), error = false)
        if (searchQuery.isEmpty() || pageNumber == null) return
        val submittedQuery = searchQuery
        searchJob = viewModelScope.launch {
            try {
                val page = source.search(submittedQuery, newest, pageNumber)
                searchResults = Page((previous.items + page.stories).distinctBy(Story::id), page.nextPage)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                searchResults = previous.copy(loading = false, error = true)
            }
        }
    }

    fun openDiscussion(id: Long, story: Story? = null) {
        if (discussion?.id == id) return
        previousDiscussions.clear()
        showDiscussion(id, story)
    }

    fun pushDiscussion(id: Long) {
        val current = discussion
        if (current?.id == id) return
        if (current != null) previousDiscussions.addLast(current)
        showDiscussion(id)
    }

    private fun showDiscussion(id: Long, story: Story? = null) {
        discussion = DiscussionUi(id, story)
        loadDiscussion()
    }

    fun closeDiscussion() {
        discussionJob?.cancel()
        val restored = previousDiscussions.removeLastOrNull()
        if (restored?.comments?.loading == true) {
            discussion = restored.copy(comments = restored.comments.copy(loading = false))
            loadDiscussion(append = restored.comments.next != null)
        } else {
            discussion = restored
        }
    }

    fun loadDiscussion(append: Boolean = false) {
        val current = discussion ?: return
        val previous = if (append) current.comments else Page()
        val url = if (append) previous.next else "$HN/item?id=${current.id}"
        if (url == null || (append && previous.loading)) return
        discussionJob?.cancel()
        discussion = current.copy(comments = previous.copy(loading = true, error = false))
        discussionJob = viewModelScope.launch {
            try {
                val page = source.discussion(url)
                discussion = discussion?.copy(
                    story = page.story ?: current.story,
                    bodyHtml = page.bodyHtml ?: current.bodyHtml,
                    comments = Page((previous.items + page.comments).distinctBy(Comment::id), page.nextUrl),
                )
                if (!append) markRead(current.id)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                discussion = discussion?.copy(comments = previous.copy(loading = false, error = true))
            }
        }
    }

    fun toggleThread(id: Long) {
        val current = discussion ?: return
        discussion = current.copy(
            collapsed = if (id in current.collapsed) current.collapsed - id else current.collapsed + id,
        )
    }

    fun toggleBookmark(story: Story) = store.update { settings ->
        val saved = settings.bookmarks
        settings.copy(bookmarks = if (saved.any { it.id == story.id }) {
            saved.filterNot { it.id == story.id }
        } else listOf(story) + saved)
    }

    fun markRead(id: Long) = store.update { settings ->
        if (id in settings.readStories) settings
        else settings.copy(readStories = (listOf(id) + settings.readStories).take(5_000).toSet())
    }
}
