package com.terra7018.hackers

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class BrowsingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val story = Story(1, "Terminal stories", null, null, "alice", 12, 2, "1 hour ago")

    @Test
    fun browsesCategoriesAndCollapsesAThreadWhileKeepingItsRoot() {
        start()
        compose.onNodeWithText("Ask").performClick()
        compose.onNodeWithText(story.title).assertIsDisplayed().performClick()
        compose.onNodeWithText("A nested reply").assertIsDisplayed()
        compose.onNodeWithContentDescription("Collapse thread by alice").performClick()
        compose.onNodeWithText("A nested reply").assertDoesNotExist()
        compose.onNodeWithContentDescription("Expand thread by alice")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1 reply hidden"))
            .performClick()
        compose.onNodeWithText("A nested reply").assertIsDisplayed()
        compose.onNodeWithContentDescription("Collapse thread by alice")
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    @Test
    fun searchesAndReopensALocallySavedStory() {
        val store = start()
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithText("Search Hacker News").performTextInput("terminal")
        compose.onNodeWithText("Search Hacker News").performImeAction()
        compose.onNodeWithText(story.title).performClick()
        compose.onNodeWithContentDescription("Bookmark").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Bookmarks").performClick()
        compose.onNodeWithText(story.title).assertIsDisplayed()
        check(store.settings.value.bookmarks.single().id == story.id)
        check(UserStore(compose.activity.getSharedPreferences("instrumented", 0))
            .settings.value.bookmarks.single().id == story.id)
    }

    @Test
    fun failedDiscussionStaysUnreadAndSuccessfulRetryPersistsReadStatus() {
        start(failFirstDiscussion = true)
        val preferences = compose.activity.getSharedPreferences("instrumented", 0)
        compose.onNodeWithText("Ask").performClick()
        compose.onNodeWithText(story.title).performClick()
        compose.onNodeWithText("Couldn’t load this discussion.").assertIsDisplayed()
        check(story.id !in UserStore(preferences).settings.value.readStories)

        compose.onNodeWithText("Retry").performClick()
        compose.onNodeWithText("A root comment").assertIsDisplayed()
        check(story.id in UserStore(preferences).settings.value.readStories)
    }

    @Test
    fun failedRefreshKeepsStoriesReadableAndRetryReplacesThem() {
        start(failAskRefresh = true)
        compose.onNodeWithText("Ask").performClick()
        compose.onNodeWithText(story.title).assertIsDisplayed()
        compose.onNodeWithContentDescription("Refresh").performClick()

        compose.onNodeWithText("Showing previously loaded stories.")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .assertIsDisplayed()
        compose.onNodeWithText(story.title).assertIsDisplayed().performClick()
        compose.onNodeWithText("A root comment").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Retry").performClick()

        compose.onNodeWithText("Updated terminal stories").assertIsDisplayed()
        compose.onNodeWithText(story.title).assertDoesNotExist()
        compose.onNodeWithText("Retry").assertDoesNotExist()
    }

    @Test
    fun aNewModelRestoresTheDiscussionAndItsSearch() {
        val store = freshStore()
        val source = fakeSource(distinguishSearchOrder = true)
        val savedState = SavedStateHandle()
        val model = compose.runOnUiThread { mutableStateOf(HackersViewModel(source, store, savedState)) }
        compose.setContent { HackersApp(model.value) }
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithText("Newest").performClick()
        compose.onNodeWithText("Search Hacker News").performTextInput("terminal")
        compose.onNodeWithText("Search Hacker News").performImeAction()
        compose.onNodeWithText("Newest terminal story").performClick()
        compose.onNodeWithText("A root comment").assertIsDisplayed()

        compose.runOnIdle { model.value = HackersViewModel(source, store, savedState) }

        compose.onNodeWithText("A root comment").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Newest").assertIsSelected()
        compose.onNodeWithText("Newest terminal story").assertIsDisplayed()
        compose.runOnIdle { model.value = HackersViewModel(source, store, savedState) }
        compose.onNodeWithText("A root comment").assertDoesNotExist()
    }

    @Test
    fun returnsToBookmarksAfterRestoringADiscussion() {
        val store = freshStore().apply { update { it.copy(bookmarks = listOf(story)) } }
        val source = fakeSource()
        val savedState = SavedStateHandle()
        val model = compose.runOnUiThread { mutableStateOf(HackersViewModel(source, store, savedState)) }
        compose.setContent { HackersApp(model.value) }
        compose.onNodeWithContentDescription("Bookmarks").performClick()
        compose.onNodeWithText(story.title).performClick()
        compose.onNodeWithText("A root comment").assertIsDisplayed()

        compose.runOnIdle { model.value = HackersViewModel(source, store, savedState) }

        compose.onNodeWithText("A root comment").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Bookmarks").assertIsDisplayed()
        compose.onNodeWithText(story.title).assertIsDisplayed()
    }

    @Test
    fun retryScrollsToTopOnlyAfterReplacingTheFeed() {
        val tail = (2L..20L).map { story.copy(id = it, title = "Story $it") }
        start(failAskRefresh = true, feedTail = tail)
        compose.onNodeWithText("Ask").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(9)
        compose.onNodeWithText("Story 10").assertIsDisplayed()

        compose.onNodeWithContentDescription("Refresh").performClick()
        compose.onNodeWithText("Story 10").assertIsDisplayed()
        compose.onNodeWithText("Retry").performClick()

        compose.onNodeWithText("Updated terminal stories").assertIsDisplayed()
    }

    @Test
    fun autoPaginatesOnScrollPreservesScrollOnSystemBackAndCachesCategories() {
        val page1 = (1L..12L).map { i ->
            Story(i, "Top story $i", "https://example.org/$i", "example.org", "alice", 10, 5, "1 hour ago")
        }
        val page2 = listOf(
            Story(13L, "Page two story", "https://example.org/13", "example.org", "bob", 20, 3, "2 hours ago"),
        )
        var topFetches = 0
        val source = object : NewsSource {
            override suspend fun feed(url: String): FeedPage = when {
                url.endsWith("/news") -> {
                    topFetches += 1
                    FeedPage(page1, "$HN/news?p=2")
                }
                url.endsWith("/news?p=2") -> FeedPage(page2, null)
                url.endsWith("/ask") -> FeedPage(listOf(story), null)
                else -> FeedPage(emptyList(), null)
            }

            override suspend fun discussion(url: String) = DiscussionPage(
                page2.single(), null, listOf(Comment(99, 0, "bob", "now", "Great read")), null,
            )

            override suspend fun search(query: String, newest: Boolean, page: Int) = SearchPage(emptyList(), null)
        }
        startWith(source)

        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Top story 12"))
        compose.waitUntil(5_000) {
            runCatching { compose.onNodeWithText("Page two story").assertIsDisplayed() }.isSuccess
        }

        compose.onNodeWithText("Page two story").performClick()
        compose.onNodeWithText("Great read").assertIsDisplayed()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Page two story").assertIsDisplayed()

        compose.onNodeWithText("Ask").performClick()
        compose.onNodeWithText(story.title).assertIsDisplayed()
        compose.onNodeWithText("Top").performClick()
        compose.onNodeWithText("Page two story").assertIsDisplayed()
        check(topFetches == 1)
    }

    @Test
    fun refreshFailureKeepsLoadedStoriesAndRetryUpdatesFeed() {
        var calls = 0
        val initial = Story(10, "Initial headline", "https://example.org/10", "example.org", "alice", 10, 1, "1 hour ago")
        val refreshed = Story(11, "Refreshed headline", "https://example.org/11", "example.org", "bob", 50, 9, "now")
        val source = object : NewsSource {
            override suspend fun feed(url: String): FeedPage {
                calls += 1
                return when (calls) {
                    1 -> FeedPage(listOf(initial), null)
                    2 -> throw IOException("Offline")
                    else -> FeedPage(listOf(refreshed), null)
                }
            }

            override suspend fun discussion(url: String) = DiscussionPage(initial, null, emptyList(), null)
            override suspend fun search(query: String, newest: Boolean, page: Int) = SearchPage(emptyList(), null)
        }
        startWith(source)

        compose.onNodeWithText(initial.title).assertIsDisplayed()
        compose.onNodeWithContentDescription("Refresh").performClick()
        compose.onNodeWithText("Couldn’t refresh stories.").assertIsDisplayed()
        compose.onNodeWithText(initial.title).assertIsDisplayed()

        compose.onNodeWithText("Retry").performClick()
        compose.onNodeWithText(refreshed.title).assertIsDisplayed()
    }

    @Test
    fun updatesSettingsPersistsThemeAndExposesSectionHeadings() {
        val store = start()
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading) and
                SemanticsMatcher.expectValue(SemanticsProperties.Text, listOf(androidx.compose.ui.text.AnnotatedString("Appearance"))),
        ).assertIsDisplayed()
        compose.onNodeWithText("Dark").performClick()
        compose.onNodeWithText("Dark").assertIsSelected()
        compose.onNodeWithText("Compact feed").performClick()
        check(store.settings.value.theme == ThemeMode.DARK)
        check(store.settings.value.compact)
        val persisted = UserStore(compose.activity.getSharedPreferences("instrumented", 0)).settings.value
        check(persisted.theme == ThemeMode.DARK)
        check(persisted.compact)
    }

    private fun start(
        failFirstDiscussion: Boolean = false,
        failAskRefresh: Boolean = false,
        feedTail: List<Story> = emptyList(),
    ): UserStore = startWith(fakeSource(failFirstDiscussion, failAskRefresh, feedTail))

    private fun freshStore(): UserStore {
        val preferences = compose.activity.getSharedPreferences("instrumented", 0)
        preferences.edit().clear().commit()
        return UserStore(preferences)
    }

    private fun fakeSource(
        failFirstDiscussion: Boolean = false,
        failAskRefresh: Boolean = false,
        feedTail: List<Story> = emptyList(),
        distinguishSearchOrder: Boolean = false,
    ): NewsSource =
        object : NewsSource {
            private var shouldFail = failFirstDiscussion
            private var askRequests = 0

            override suspend fun feed(url: String): FeedPage {
                if (!url.endsWith("/ask")) return FeedPage(emptyList(), null)
                val request = ++askRequests
                if (failAskRefresh && request == 2) throw IOException("Offline")
                val result = if (failAskRefresh && request > 2) story.copy(title = "Updated terminal stories") else story
                return FeedPage(listOf(result) + feedTail, null)
            }

            override suspend fun discussion(url: String): DiscussionPage {
                if (shouldFail) {
                    shouldFail = false
                    throw IOException("Offline")
                }
                return DiscussionPage(
                    story, null, listOf(
                        Comment(2, 0, "alice", "now", "A root comment"),
                        Comment(3, 1, "bob", "now", "A nested reply"),
                    ), null,
                )
            }

            override suspend fun search(query: String, newest: Boolean, page: Int): SearchPage {
                val result = if (distinguishSearchOrder && newest) story.copy(title = "Newest terminal story") else story
                return SearchPage(if (query == "terminal") listOf(result) else emptyList(), null)
            }
        }

    private fun startWith(source: NewsSource): UserStore {
        val store = freshStore()
        val model = compose.runOnUiThread { HackersViewModel(source, store) }
        compose.setContent { HackersApp(model) }
        return store
    }
}
