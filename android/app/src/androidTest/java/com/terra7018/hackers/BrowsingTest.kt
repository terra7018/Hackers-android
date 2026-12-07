package com.terra7018.hackers

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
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
        compose.onNodeWithContentDescription("Expand thread by alice").performClick()
        compose.onNodeWithText("A nested reply").assertIsDisplayed()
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

        compose.onNodeWithText("Couldn’t refresh. Showing previously loaded stories.").assertIsDisplayed()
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

    private fun start(
        failFirstDiscussion: Boolean = false,
        failAskRefresh: Boolean = false,
        feedTail: List<Story> = emptyList(),
    ): UserStore {
        val store = freshStore()
        val source = fakeSource(failFirstDiscussion, failAskRefresh, feedTail)
        val model = compose.runOnUiThread { HackersViewModel(source, store) }
        compose.setContent { HackersApp(model) }
        return store
    }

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
}
