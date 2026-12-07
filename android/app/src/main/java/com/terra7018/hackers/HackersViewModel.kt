package com.terra7018.hackers

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }
enum class FeedRefresh { IDLE, LOADING, FAILED }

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
    val error: Boolean = false,
)

data class DiscussionUi(
    val id: Long,
    val story: Story? = null,
    val bodyHtml: String? = null,
    val comments: Page<Comment, String> = Page(),
    val collapsed: Set<Long> = emptySet(),
)

class HackersViewModel(
    private val source: NewsSource,
    val store: UserStore,
    private val savedState: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    var category by mutableStateOf(
        if (savedState.get<Any>("showBookmarks") == true) Category.BOOKMARKS
        else store.settings.value.takeIf { it.rememberCategory }?.lastCategory ?: Category.TOP,
    )
        private set
    var feed by mutableStateOf(Page<Story, String>())
        private set
    var feedRefresh by mutableStateOf(FeedRefresh.IDLE)
        private set
    var feedRefreshVersion by mutableStateOf(0)
        private set
    var searchResults by mutableStateOf(Page<Story, Int>())
        private set
    var searchQuery by mutableStateOf((savedState.get<Any>("searchQuery") as? String).orEmpty())
        private set
    var newestFirst by mutableStateOf(savedState.get<Any>("newestFirst") as? Boolean ?: false)
        private set
    var discussion by mutableStateOf<DiscussionUi?>(null)
        private set
    private var feedJob: Job? = null
    private var searchJob: Job? = null
    private var discussionJob: Job? = null

    init {
        loadFeed()
        if (searchQuery.isNotEmpty()) search(searchQuery)
        (savedState.get<Any>("discussionId") as? Long)?.takeIf { it > 0 }?.let { id ->
            openDiscussion(id, store.settings.value.bookmarks.firstOrNull { it.id == id })
        }
    }

    fun selectCategory(selected: Category) {
        if (category == selected) return
        category = selected
        savedState["showBookmarks"] = selected == Category.BOOKMARKS
        if (selected != Category.BOOKMARKS) store.update { it.copy(lastCategory = selected) }
        feed = Page()
        loadFeed()
    }

    fun loadFeed(append: Boolean = false) {
        val refresh = !append && feed.items.isNotEmpty()
        val previous = if (append || refresh) feed else Page()
        val url = if (append) previous.next else category.path?.let { "$HN/$it" }
        if (append && (url == null || feed.loading || feedRefresh == FeedRefresh.LOADING)) return
        feedJob?.cancel()
        if (!append) feedRefresh = if (refresh) FeedRefresh.LOADING else FeedRefresh.IDLE
        feed = previous.copy(loading = !refresh && url != null, error = false)
        if (url == null) return
        feedJob = viewModelScope.launch {
            try {
                val page = source.feed(url)
                val stories = if (append) previous.items + page.stories else page.stories
                feed = Page(stories.distinctBy(Story::id), page.nextUrl)
                if (refresh) {
                    feedRefresh = FeedRefresh.IDLE
                    feedRefreshVersion++
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (refresh) feedRefresh = FeedRefresh.FAILED
                else feed = previous.copy(loading = false, error = true)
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
        savedState["searchQuery"] = searchQuery
        savedState["newestFirst"] = newestFirst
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
        savedState["discussionId"] = id
        discussion = DiscussionUi(id, story)
        loadDiscussion()
    }

    fun closeDiscussion() {
        discussionJob?.cancel()
        savedState.remove<Any>("discussionId")
        discussion = null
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
