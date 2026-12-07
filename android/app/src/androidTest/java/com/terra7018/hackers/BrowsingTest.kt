package com.terra7018.hackers

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasScrollToNodeAction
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
        val moreResults = (10L..30L).map { story.copy(id = it, title = "More terminal results $it") }
        start(moreSearchResults = moreResults)
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithText("Search Hacker News").performTextInput("terminal")
        waitForStory(story)
        compose.onNodeWithText(story.title).assertIsDisplayed()

        compose.onNode(hasScrollToNodeAction()).performScrollToIndex(moreResults.size)
        compose.onNodeWithText(moreResults.last().title).assertIsDisplayed()
        compose.onNodeWithText(story.title).assertIsNotDisplayed()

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
        compose.onNodeWithContentDescription("Bookmark: ${story.title}").performClick()
        compose.onNodeWithText(story.title)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Bookmarks").performClick()
        compose.onNodeWithText(story.title).assertIsDisplayed()
        check(UserStore(preferences).settings.value.bookmarks.single().id == story.id)

        compose.onNodeWithContentDescription("Remove bookmark: ${story.title}").performClick()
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
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Read"))

        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Dim read stories").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText(story.title)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Read"))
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

    private fun waitForStory(story: Story) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(story.title).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun start(
        failFirstDiscussion: Boolean = false,
        initialSettings: UserSettings = UserSettings(),
        restoration: StateRestorationTester? = null,
        moreSearchResults: List<Story> = emptyList(),
    ): UserStore {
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
                SearchPage(
                    if (query == "terminal") listOf(if (newest) newestStory else story) + moreSearchResults else emptyList(),
                    null,
                )
        }
        return startWith(source, initialSettings, restoration)
    }

    private fun startWith(
        source: NewsSource,
        initialSettings: UserSettings = UserSettings(),
        restoration: StateRestorationTester? = null,
    ): UserStore {
        val preferences = compose.activity.getSharedPreferences("instrumented", 0)
        preferences.edit().clear().commit()
        val store = UserStore(preferences)
        store.update { initialSettings }
        val model = compose.runOnUiThread { HackersViewModel(source, store) }
        if (restoration == null) compose.setContent { HackersApp(model) }
        else restoration.setContent { HackersApp(model) }
        return store
    }
}
