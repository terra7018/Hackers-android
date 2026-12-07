package com.terra7018.hackers

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class BrowsingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val story = Story(1, "Terminal stories", null, null, "alice", 12, 2, "1 hour ago")
    private val newestStory = story.copy(id = 4, title = "Latest terminal story")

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
        waitForStory(story)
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
    fun searchesAsYouTypeAndCanChangeSortAndClear() {
        start()
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithText("Search Hacker News").performTextInput("terminal")
        waitForStory(story)
        compose.onNodeWithText(story.title).assertIsDisplayed()

        compose.onNodeWithText("Newest").performClick()
        waitForStory(newestStory)
        compose.onNodeWithText(newestStory.title).assertIsDisplayed()
        compose.onNodeWithText(story.title).assertDoesNotExist()

        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.onNodeWithText("Search Hacker News stories by keyword.").assertIsDisplayed()
        compose.onNodeWithText(newestStory.title).assertDoesNotExist()
    }

    @Test
    fun reopeningSearchFocusesTheExistingQuery() {
        start()
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithText("Search Hacker News").assertIsFocused()
        compose.onNodeWithText("Search Hacker News").performTextInput("terminal")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithText("terminal").assertIsFocused()

        waitForStory(story)
        compose.onNodeWithText(story.title).performClick()
        compose.onNodeWithText("Discussion").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("terminal").assertIsNotFocused()
    }

    @Test
    fun restoringSearchPreservesWhetherTheQueryFieldWasFocused() {
        val restoration = StateRestorationTester(compose)
        start(restoration = restoration)
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithText("Search Hacker News").performTextInput("terminal")

        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("terminal").assertIsFocused().performImeAction()

        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("terminal").assertIsNotFocused()
    }

    @Test
    fun savesSearchResultsAndRemovesBookmarksWithoutOpeningDiscussion() {
        start()
        val preferences = compose.activity.getSharedPreferences("instrumented", 0)
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithText("Search Hacker News").performTextInput("terminal")
        waitForStory(story)
        compose.onNodeWithContentDescription("Bookmark").performClick()
        compose.onNodeWithText(story.title)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Unread"))
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Bookmarks").performClick()
        compose.onNodeWithText(story.title).assertIsDisplayed()
        check(UserStore(preferences).settings.value.bookmarks.single().id == story.id)

        compose.onNodeWithContentDescription("Remove bookmark").performClick()
        compose.onNodeWithText(story.title).assertDoesNotExist()
        check(UserStore(preferences).settings.value.bookmarks.isEmpty())
    }

    @Test
    fun closingBookmarksReturnsToCurrentFeedWhenCategoryMemoryIsOff() {
        start(initialSettings = UserSettings(rememberCategory = false, lastCategory = Category.ASK))
        compose.onNodeWithText("Top").assertIsSelected()
        compose.onNodeWithContentDescription("Bookmarks").performClick()
        compose.onNodeWithContentDescription("Bookmarks").performClick()
        compose.onNodeWithText("Top").assertIsSelected()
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
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText(story.title)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Read, dimmed"))

        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Dim read stories").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText(story.title)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    private fun waitForStory(story: Story) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(story.title).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun start(
        failFirstDiscussion: Boolean = false,
        initialSettings: UserSettings = UserSettings(),
        restoration: StateRestorationTester? = null,
    ): UserStore {
        val preferences = compose.activity.getSharedPreferences("instrumented", 0)
        preferences.edit().clear().commit()
        val store = UserStore(preferences)
        store.update { initialSettings }
        val source = object : NewsSource {
            private var shouldFail = failFirstDiscussion

            override suspend fun feed(url: String) =
                FeedPage(if (url.endsWith("/ask")) listOf(story) else emptyList(), null)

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

            override suspend fun search(query: String, newest: Boolean, page: Int) =
                SearchPage(if (query == "terminal") listOf(if (newest) newestStory else story) else emptyList(), null)
        }
        val model = compose.runOnUiThread { HackersViewModel(source, store) }
        if (restoration == null) compose.setContent { HackersApp(model) }
        else restoration.setContent { HackersApp(model) }
        return store
    }
}
