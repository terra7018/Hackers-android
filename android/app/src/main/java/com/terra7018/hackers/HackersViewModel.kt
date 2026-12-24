package com.terra7018.hackers

import android.content.SharedPreferences
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

class UserStore(
    private val preferences: SharedPreferences,
    private val publishBookmarks: () -> Unit = {},
) {
    private val gson = Gson()
    private val settingsType = object : TypeToken<UserSettings>() {}.type
    private val current = mutableStateOf(
        runCatching {
            gson.fromJson<UserSettings>(preferences.getString("settings", null), settingsType)
        }.getOrNull() ?: UserSettings(),
    )
    val settings: androidx.compose.runtime.State<UserSettings> get() = current

    fun update(transform: (UserSettings) -> UserSettings) {
        val previous = current.value
        val updated = transform(previous)
        if (updated == previous) return
        current.value = updated
        preferences.edit().putString("settings", gson.toJson(updated)).apply()
        if (updated.bookmarks != previous.bookmarks) publishBookmarks()
    }
}

data class Page<T, K>(
    val items: List<T> = emptyList(),
    val next: K? = null,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: Boolean = false,
    val refreshError: Boolean = false,
    val refreshVersion: Int = 0,
)

data class DiscussionUi(
    val id: Long,
    val story: Story? = null,
    val bodyHtml: String? = null,
    val comments: Page<Comment, String> = Page(),
    val collapsed: Set<Long> = emptySet(),
    val scrollState: LazyListState = LazyListState(),
    val targetCommentId: Long? = null,
)

internal class WidgetArticleRequest(val story: Story)

class HackersViewModel(
    private val source: NewsSource,
    val store: UserStore,
    private val savedState: SavedStateHandle = SavedStateHandle(),
    private val publishFeed: (Category, List<Story>, Long) -> Unit = { _, _, _ -> },
    private val collapsedThreads: CollapsedThreadsStore? = null,
) : ViewModel() {
    private sealed interface DetailEntry
    private data class DiscussionEntry(val id: Long, val snapshot: DiscussionUi? = null) : DetailEntry
    private data class ProfileEntry(val model: ProfileViewModel) : DetailEntry

    var category by mutableStateOf(
        if (savedState.get<Any>("showBookmarks") == true) Category.BOOKMARKS
        else store.settings.value.takeIf { it.rememberCategory }?.lastCategory ?: Category.TOP,
    )
        private set
    private var feeds by mutableStateOf<Map<Category, Page<Story, String>>>(emptyMap())
    val feed: Page<Story, String> get() = feeds[category] ?: Page()
    var searchResults by mutableStateOf(Page<Story, Int>())
        private set
    var searchQuery by mutableStateOf((savedState.get<Any>("searchQuery") as? String).orEmpty())
        private set
    var newestFirst by mutableStateOf(savedState.get<Any>("newestFirst") as? Boolean ?: false)
        private set
    var discussion by mutableStateOf<DiscussionUi?>(null)
        private set
    var profile by mutableStateOf<ProfileViewModel?>(null)
        private set
    internal var pendingWidgetArticle by mutableStateOf<WidgetArticleRequest?>(null)
        private set
    private var lastFeedCategory = if (category == Category.BOOKMARKS) {
        val savedCategory = savedState.get<Any>("bookmarkReturnCategory")
        Category.entries.firstOrNull { it.path != null && it.name == savedCategory }
            ?: store.settings.value.takeIf { it.rememberCategory }?.lastCategory
            ?: Category.TOP
    } else category
    private val feedJobs = mutableMapOf<Category, Job>()
    private var searchJob: Job? = null
    private var discussionJob: Job? = null
    private val previousDetails = ArrayDeque<DetailEntry>()

    init {
        loadFeed()
        if (searchQuery.isNotBlank()) loadSearch(append = false)
        (savedState.get<Any>("discussionId") as? Long)?.takeIf { it > 0 }?.let { id ->
            (savedState.get<Any>("discussionBackStack") as? LongArray)?.forEach { previousId ->
                if (previousId > 0) previousDetails.addLast(DiscussionEntry(previousId))
            }
            showDiscussion(id, bookmarkedStory(id))
        }
    }

    fun feedRefreshVersion(category: Category): Int = feeds[category]?.refreshVersion ?: 0

    fun selectCategory(selected: Category) {
        if (category == selected || selected == Category.BOOKMARKS) return
        category = selected
        lastFeedCategory = selected
        store.update { it.copy(lastCategory = selected) }
        val cached = feeds[selected]
        if (cached == null || (cached.items.isEmpty() && !cached.loading)) {
            loadFeed()
        }
    }

    fun toggleBookmarks() {
        if (category == Category.BOOKMARKS) {
            category = lastFeedCategory
            savedState["showBookmarks"] = false
            savedState.remove<Any>("bookmarkReturnCategory")
            if (category !in feeds) loadFeed()
        } else {
            savedState["bookmarkReturnCategory"] = lastFeedCategory.name
            savedState["showBookmarks"] = true
            category = Category.BOOKMARKS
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
                val startedAt = System.currentTimeMillis()
                val page = source.feed(url)
                val items = if (append) (base.items + page.stories).distinctBy(Story::id)
                else page.stories.distinctBy(Story::id)
                val version = if (isRefresh) base.refreshVersion + 1 else base.refreshVersion
                feeds = feeds + (target to Page(items, page.nextUrl, refreshVersion = version))
                if (!append) publishFeed(target, items, startedAt)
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

    fun updateSearchQuery(query: String) {
        val previous = searchQuery.trim()
        searchQuery = query
        savedState["searchQuery"] = query
        if (previous != query.trim()) loadSearch(append = false, debounce = true)
    }

    fun updateSearchSort(newest: Boolean) {
        if (newestFirst == newest) return
        newestFirst = newest
        savedState["newestFirst"] = newest
        loadSearch(false)
    }

    fun loadSearch(append: Boolean) = loadSearch(append, debounce = false)

    private fun loadSearch(append: Boolean, debounce: Boolean) {
        val previous = if (append) searchResults else Page()
        val pageNumber = if (append) previous.next else 0
        if (append && (pageNumber == null || searchResults.loading)) return
        searchJob?.cancel()
        val query = searchQuery.trim()
        val newest = newestFirst
        searchResults = previous.copy(loading = query.isNotEmpty(), error = false)
        if (query.isEmpty() || pageNumber == null) return
        searchJob = viewModelScope.launch {
            try {
                if (debounce) delay(300)
                val page = source.search(query, newest, pageNumber)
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
        profile?.close()
        profile = null
        previousDetails.filterIsInstance<ProfileEntry>().forEach { it.model.close() }
        previousDetails.clear()
        showDiscussion(id, story)
    }

    internal fun openWidgetStory(id: Long, story: Story?, destination: StoryDestination) {
        when (storyDestination(story, destination)) {
            StoryDestination.ARTICLE -> pendingWidgetArticle = story?.let(::WidgetArticleRequest)
            StoryDestination.DISCUSSION -> {
                pendingWidgetArticle = null
                markRead(id)
                openDiscussion(id, story)
            }
        }
    }

    internal fun consumeWidgetArticle(): Story? =
        pendingWidgetArticle?.story.also { pendingWidgetArticle = null }

    fun pushDiscussion(id: Long, story: Story? = null, targetCommentId: Long? = null) {
        if (discussion?.id == id && discussion?.targetCommentId == targetCommentId) return
        stashDetail()
        showDiscussion(id, story, targetCommentId)
    }

    fun openProfile(username: String) {
        if (profile?.username == username) return
        val profileSource = source as? ProfileSource ?: return
        stashDetail()
        profile = ProfileViewModel(username, profileSource, viewModelScope)
    }

    private fun stashDetail() {
        discussion?.let { previousDetails.addLast(DiscussionEntry(it.id, it)) }
        profile?.let { previousDetails.addLast(ProfileEntry(it)) }
        discussionJob?.cancel()
        discussion = null
        profile = null
    }

    private fun showDiscussion(id: Long, story: Story? = null, targetCommentId: Long? = null) {
        saveDiscussionNavigation(id)
        discussion = DiscussionUi(id, story, targetCommentId = targetCommentId)
        loadDiscussion()
    }

    private fun bookmarkedStory(id: Long): Story? = store.settings.value.bookmarks.firstOrNull { it.id == id }

    private fun saveDiscussionNavigation(id: Long?) {
        if (id == null) savedState.remove<Any>("discussionId")
        else savedState["discussionId"] = id
        val discussionStack = previousDetails.takeLastWhile { it is DiscussionEntry }.filterIsInstance<DiscussionEntry>()
        if (discussionStack.isEmpty()) savedState.remove<Any>("discussionBackStack")
        else savedState["discussionBackStack"] = discussionStack.map { it.id }.toLongArray()
    }

    fun closeDetail() {
        discussionJob?.cancel()
        discussion = null
        profile?.close()
        profile = null
        val previous = previousDetails.removeLastOrNull()
        if (previous is ProfileEntry) {
            saveDiscussionNavigation(null)
            profile = previous.model
            return
        }
        val entry = previous as? DiscussionEntry
        val restored = entry?.snapshot
        if (entry != null && restored == null) {
            showDiscussion(entry.id, bookmarkedStory(entry.id))
            return
        }
        saveDiscussionNavigation(restored?.id)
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
                val loaded = (previous.items + page.comments).distinctBy(Comment::id)
                val target = current.targetCommentId
                val focused = if (target != null && target != current.id && page.nextUrl == null && loaded.none { it.id == target }) {
                    try {
                        source.discussion("$HN/item?id=$target").comments
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        emptyList()
                    }
                } else emptyList()
                val comments = if (focused.any { it.id == target }) focused else loaded
                val restored = if (!append && collapsedThreads != null) {
                    val storyId = page.story?.id ?: current.id
                    withContext(Dispatchers.IO) {
                        collapsedThreads.choices(storyId).filterValues { it }.keys
                    }
                } else null
                discussion = discussion?.let { active ->
                    val collapsed = restored ?: active.collapsed
                    active.copy(
                        story = page.story ?: current.story,
                        bodyHtml = page.bodyHtml ?: current.bodyHtml,
                        comments = Page(comments, page.nextUrl),
                        collapsed = active.targetCommentId?.let { revealComment(comments, collapsed, it) } ?: collapsed,
                    )
                }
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
        val storyId = current.story?.id ?: current.id
        val collapsed = id !in current.collapsed
        fun updated(choices: Set<Long>) = if (collapsed) choices + id else choices - id
        discussion = current.copy(collapsed = updated(current.collapsed))
        for (index in previousDetails.indices) {
            val entry = previousDetails[index] as? DiscussionEntry ?: continue
            val snapshot = entry.snapshot ?: continue
            if ((snapshot.story?.id ?: snapshot.id) == storyId) {
                previousDetails[index] = entry.copy(snapshot = snapshot.copy(collapsed = updated(snapshot.collapsed)))
            }
        }
        collapsedThreads?.setCollapsed(collapsed, commentId = id, storyId = storyId)
    }

    fun clearCommentTarget() {
        discussion = discussion?.copy(targetCommentId = null)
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
