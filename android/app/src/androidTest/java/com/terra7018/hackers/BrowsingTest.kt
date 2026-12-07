package com.terra7018.hackers

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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

    private fun start(failFirstDiscussion: Boolean = false): UserStore {
        val preferences = compose.activity.getSharedPreferences("instrumented", 0)
        preferences.edit().clear().commit()
        val store = UserStore(preferences)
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
                SearchPage(if (query == "terminal") listOf(story) else emptyList(), null)
        }
        val model = compose.runOnUiThread { HackersViewModel(source, store) }
        compose.setContent { HackersApp(model) }
        return store
    }
}
