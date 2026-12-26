package com.terra7018.hackers

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.SavedStateHandle
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.jsoup.HttpStatusException
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.SocketException

class BrowsingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val story = Story(1, "Terminal stories", null, null, "alice", 12, 2, "1 hour ago")
    private val newestStory = story.copy(id = 4, title = "Latest terminal story")

    @Test
    fun manualCollapseSurvivesReopeningAndDeepLinkRevealDoesNotOverwriteIt() {
        val file = File.createTempFile("collapse", ".json", compose.activity.cacheDir)
        try {
            val source = fakeSource()
            val store = freshStore()
            val collapsedThreads = CollapsedThreadsStore(file)
            fun viewModel(news: NewsSource = source) =
                HackersViewModel(news, store, collapsedThreads = collapsedThreads)
            val model = compose.runOnUiThread { mutableStateOf(viewModel()) }
            compose.setContent { HackersApp(model.value) }

            compose.onNodeWithText("Ask").performClick()
            compose.onNodeWithText(story.title).performClick()
            waitForText("A nested reply")
            compose.onNodeWithContentDescription("Collapse thread by alice").performClick()
            compose.onNodeWithText("A nested reply").assertDoesNotExist()

            compose.runOnIdle { model.value = viewModel().apply { openDiscussion(story.id, story) } }
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasContentDescription("Expand thread by alice")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("A nested reply").assertDoesNotExist()

            compose.runOnIdle { model.value.pushDiscussion(story.id, story, targetCommentId = 3) }
            waitForText("A nested reply")
            compose.onNodeWithText("A nested reply").assertIsDisplayed()
            assertEquals(mapOf(2L to true), collapsedThreads.choices(story.id))

            val nextPage = "$HN/item?id=${story.id}&p=2"
            val pagedSource = object : NewsSource by source {
                override suspend fun discussion(url: String): DiscussionPage {
                    val full = source.discussion(url)
                    return if (url == nextPage) DiscussionPage(null, null, full.comments.drop(1), null)
                    else full.copy(comments = full.comments.take(1), nextUrl = nextPage)
                }
            }
            compose.runOnIdle {
                model.value = viewModel(pagedSource).apply { pushDiscussion(story.id, story, targetCommentId = 3) }
            }
            waitForText("A nested reply")
            compose.onNodeWithText("A nested reply").assertIsDisplayed()
            assertEquals(mapOf(2L to true), CollapsedThreadsStore(file).choices(story.id))
        } finally {
            file.delete()
        }
    }

    @Test
    fun permalinkTogglesUseTheStoryIdAndUpdateTheStashedDiscussion() {
        val file = File.createTempFile("collapse", ".json", compose.activity.cacheDir)
        try {
            val permalinkId = 2L
            val storySource = fakeSource()
            val source = object : NewsSource by storySource {
                override suspend fun discussion(url: String): DiscussionPage =
                    storySource.discussion(if (itemId(url) == permalinkId) story.discussionUrl else url)
            }
            val collapsedThreads = CollapsedThreadsStore(file)
            collapsedThreads.setCollapsed(true, commentId = permalinkId, storyId = story.id)
            val store = freshStore()
            val model = compose.runOnUiThread {
                HackersViewModel(source, store, collapsedThreads = collapsedThreads).apply {
                    openDiscussion(story.id, story)
                }
            }
            compose.setContent { HackersApp(model) }
            val expand = hasContentDescription("Expand thread by alice")
            fun waitForCollapsedThread() {
                compose.waitUntil(5_000) { compose.onAllNodes(expand).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("A nested reply").assertDoesNotExist()
            }
            waitForCollapsedThread()

            compose.runOnIdle { model.pushDiscussion(permalinkId) }
            waitForCollapsedThread()
            compose.onNode(expand).performClick()
            waitForText("A nested reply")
            assertEquals(mapOf(permalinkId to false), collapsedThreads.choices(story.id))
            assertTrue(collapsedThreads.choices(permalinkId).isEmpty())

            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("A nested reply").assertIsDisplayed()

            compose.runOnIdle { model.pushDiscussion(permalinkId) }
            waitForText("A nested reply")
            compose.onNodeWithContentDescription("Collapse thread by alice").performClick()
            waitForCollapsedThread()

            compose.onNodeWithContentDescription("Back").performClick()
            waitForCollapsedThread()
            assertEquals(mapOf(permalinkId to true), collapsedThreads.choices(story.id))
        } finally {
            file.delete()
        }
    }

    @Test
    fun opensProfilesFromPostsAndCommentsAndRoutesCommentHistory() {
        val source = object : NewsSource by fakeSource(longDiscussion = true), ProfileSource {
            override suspend fun publicProfile(username: String) =
                PublicProfile(username, "<p>Public bio</p>", 23, "October 9, 2006")

            override suspend fun profilePosts(username: String, sort: ProfilePostSort, page: Int) =
                SearchPage(listOf(if (sort == ProfilePostSort.POPULAR) newestStory else story), null)

            override suspend fun profileComments(username: String, page: Int) =
                ProfileCommentsPage(listOf(ProfileComment(38, story.id, story.title, "Activity excerpt", "3 days ago")), null)
        }
        val store = freshStore()
        val model = compose.runOnUiThread { HackersViewModel(source, store) }
        compose.setContent { HackersApp(model) }
        compose.onNodeWithText("Ask").performClick()
        compose.onNodeWithContentDescription("Post options: ${story.title}").performClick()
        compose.onNodeWithText("View Profile").performClick()
        compose.onNodeWithText("Public bio", substring = true).assertIsDisplayed()
        compose.onNodeWithText("23 karma").assertIsDisplayed()
        compose.onNodeWithText("Joined October 9, 2006").assertIsDisplayed()
        compose.onNodeWithContentDescription("1 hour ago", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Share profile").assertIsDisplayed()
        compose.onNodeWithContentDescription("Sort posts").performClick()
        compose.onNodeWithText("Popular").performClick()
        compose.onNodeWithText(newestStory.title).assertIsDisplayed()
        compose.onNodeWithContentDescription("Bookmark: ${newestStory.title}").performClick()
        assertTrue(store.settings.value.bookmarks.any { it.id == newestStory.id })
        compose.runOnIdle {
            model.handleDiscussionIntent(compose.activity.customTabDiscussionIntent(story.discussionUrl))
        }
        compose.onNodeWithText("A nested reply").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText(newestStory.title).assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText(story.title).performClick()
        compose.onNodeWithText("alice", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Public bio", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("A nested reply").assertIsDisplayed()
        compose.onNodeWithText("A root comment", substring = true, useUnmergedTree = true)
            .performTouchInput { longClick(topLeft + center / 3f) }
        compose.onNodeWithText("View Profile").performClick()
        compose.onNodeWithText("Public bio", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Comments").performClick()
        compose.onNodeWithContentDescription("3 days ago", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Sort posts").assertDoesNotExist()
        compose.onNodeWithText(story.title).performClick()
        compose.onNodeWithText("A nested reply").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Activity excerpt").performClick()
        compose.onNodeWithText("Further down is a", substring = true).assertIsDisplayed()
    }

    @Test
    fun showsPostAgeAboveTitleAndAfterCompactPoints() {
        val linkedStory = story.copy(
            id = 5, title = "Linked terminal story", articleUrl = "https://example.com/",
            domain = "example.com", score = 15, age = "2 months ago",
        )
        start(feedTail = listOf(linkedStory))
        compose.onNodeWithText("Ask").performClick()

        val title = compose.onNodeWithText(linkedStory.title, useUnmergedTree = true)
        val domain = compose.onNodeWithText("example.com", useUnmergedTree = true)
        val regularAge = compose.onNodeWithContentDescription("2 months ago", useUnmergedTree = true)
            .assertIsDisplayed()
        val ageBounds = regularAge.fetchSemanticsNode().boundsInRoot
        assertTrue(domain.fetchSemanticsNode().boundsInRoot.right <= ageBounds.left)
        assertTrue(ageBounds.bottom <= title.fetchSemanticsNode().boundsInRoot.top)
        compose.onNodeWithText("15 points · alice", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("1 hour ago", useUnmergedTree = true).assertIsDisplayed()

        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Compact feed").performClick()
        compose.onNodeWithContentDescription("Back").performClick()

        val compactMetadata =
            compose.onNodeWithContentDescription("15 pts · 2 months ago", useUnmergedTree = true)
                .assertIsDisplayed()
        assertTrue(compactMetadata.fetchSemanticsNode().boundsInRoot.bottom <= title.fetchSemanticsNode().boundsInRoot.top)
        compose.onNodeWithText("15 points · alice", useUnmergedTree = true).assertDoesNotExist()
    }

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
    fun switchesFeedRowTapsBetweenDiscussionAndArticleWithoutChangingCommentPill() {
        val linkedStory = story.copy(
            id = 5, title = "Linked terminal story", articleUrl = "https://example.com/", commentCount = 7,
        )
        val source = fakeSource(feedTail = listOf(linkedStory))
        val store = startWith(object : NewsSource by source {
            override suspend fun discussion(url: String): DiscussionPage =
                if (itemId(url) == linkedStory.id) {
                    DiscussionPage(linkedStory, "Linked story discussion", emptyList(), null)
                } else {
                    source.discussion(url)
                }
        })
        compose.onNodeWithText("Ask").performClick()

        var browserIntent: Intent? = null
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_VIEW) return null
                browserIntent = intent
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.addMonitor(monitor)
        try {
            val title = compose.onNodeWithText(linkedStory.title, useUnmergedTree = true)
            val pill = compose.onNodeWithText("7 comments")
            val linkedDiscussion = compose.onNodeWithText("Linked story discussion", useUnmergedTree = true)
            val back = compose.onNodeWithContentDescription("Back")
            val settings = compose.onNodeWithContentDescription("Settings")
            val openArticlesByDefault = compose.onNodeWithText("Open articles by default")

            title.performTouchInput { click() }
            linkedDiscussion.assertIsDisplayed()
            back.performClick()
            pill.assertHasClickAction().performTouchInput { click() }
            linkedDiscussion.assertIsDisplayed()
            back.performClick()
            assertEquals(null, compose.runOnIdle { browserIntent })

            settings.performClick()
            openArticlesByDefault.assertIsOff().performClick()
            openArticlesByDefault.assertIsOn()
            compose.onNodeWithText("Open links in external browser").performClick()
            back.performClick()
            val preferences = compose.activity.getSharedPreferences("instrumented", 0)
            assertTrue(UserStore(preferences).settings.value.openArticlesByDefault)
            compose.runOnIdle { store.update { it.copy(readStories = emptySet()) } }

            title.performTouchInput { click() }
            val opened = compose.runOnIdle { browserIntent }
            assertEquals(linkedStory.articleUrl, opened?.dataString)
            assertEquals(false, opened?.hasExtra("android.support.customtabs.extra.SESSION"))
            assertTrue(linkedStory.id in UserStore(preferences).settings.value.readStories)
            title.assertIsDisplayed()

            compose.runOnIdle { browserIntent = null }
            pill.performTouchInput { click() }
            linkedDiscussion.assertIsDisplayed()
            back.performClick()
            compose.onNodeWithText(story.title, useUnmergedTree = true).performTouchInput { click() }
            compose.onNodeWithText("A nested reply").assertIsDisplayed()
            back.performClick()
            assertEquals(null, compose.runOnIdle { browserIntent })

            settings.performClick()
            openArticlesByDefault.performClick().assertIsOff()
            assertEquals(false, UserStore(preferences).settings.value.openArticlesByDefault)
            back.performClick()
            title.performTouchInput { click() }
            linkedDiscussion.assertIsDisplayed()
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    fun tappingCommentBodyCollapsesButTappingItsLinkOpensTheLinkedDiscussion() {
        openLongDiscussion()
        compose.onNodeWithText("A root comment", substring = true, useUnmergedTree = true)
            .performTouchInput { click(topLeft + center / 3f) }
        compose.onNodeWithText("A nested reply").assertDoesNotExist()
        compose.onNodeWithText("A root comment", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Expand thread by alice").performClick()
        compose.onNodeWithText("A nested reply").assertIsDisplayed()

        tapLink("A root comment", "linked discussion")
        compose.onNodeWithText("Linked discussion body").assertIsDisplayed()
    }

    @Test
    fun tappingPlainSubmissionLinksUsesDiscussionAndBrowserRoutingButCommentsStayPlain() {
        val discussionUrl = "$HN/item?id=10"
        val browserUrl = "https://example.com/a?x=1&y=2#part"
        val bodyHtml = "See <i>https:&#x2F;&#x2F;news.ycombinator.com/item?id=10</i>." +
            "<p>Or https://example.com/a?x=1&amp;y=2#part."
        startWith(
            object : NewsSource {
                override suspend fun feed(url: String) =
                    FeedPage(listOf(story).takeIf { url.endsWith("/ask") }.orEmpty(), null)

                override suspend fun discussion(url: String) = if (itemId(url) == 10L) {
                    DiscussionPage(null, "Linked submission target", emptyList(), null)
                } else {
                    DiscussionPage(story, bodyHtml, listOf(Comment(2, 0, "alice", "now", "Comment: $discussionUrl")), null)
                }

                override suspend fun search(query: String, newest: Boolean, page: Int, author: String?) =
                    SearchPage(emptyList(), null)
            },
            initialSettings = UserSettings(externalBrowser = true),
        )
        compose.onNodeWithText("Ask").performClick()
        compose.onNodeWithText(story.title).performClick()

        val body = compose.onNodeWithText("See $discussionUrl", substring = true, useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertEquals(listOf(discussionUrl, browserUrl), body.getLinkAnnotations(0, body.length).map {
            val url = (it.item as LinkAnnotation.Url).url
            assertEquals(url, body.text.substring(it.start, it.end))
            url
        })
        assertTrue(body.spanStyles.any {
            it.item.fontStyle == FontStyle.Italic && body.text.substring(it.start, it.end) == discussionUrl
        })
        val comment = compose.onNodeWithText("Comment: $discussionUrl", useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertTrue(comment.getLinkAnnotations(0, comment.length).isEmpty())

        tapLink("See $discussionUrl", discussionUrl)
        compose.onNodeWithText("Linked submission target").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()

        var openedUrl: String? = null
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_VIEW) return null
                openedUrl = intent.dataString
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.addMonitor(monitor)
        try {
            tapLink("See $discussionUrl", browserUrl)
            assertEquals(browserUrl, compose.runOnIdle { openedUrl })
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    fun backFromLinkedDiscussionRestoresScrollAndCollapsedThreads() {
        openLongDiscussion()
        compose.onNodeWithContentDescription("Collapse thread by alice").performClick()
        val origin = compose.onNodeWithText("Further down", substring = true, useUnmergedTree = true)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(21)
        origin.assertIsDisplayed()
        val bounds = origin.fetchSemanticsNode().boundsInRoot

        tapLink("Further down", "linked discussion")
        compose.onNodeWithText("Linked discussion body").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        origin.assertIsDisplayed()
        assertEquals(bounds, origin.fetchSemanticsNode().boundsInRoot)

        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.onNodeWithContentDescription("Expand thread by alice").assertIsDisplayed()
        compose.onNodeWithText("A nested reply").assertDoesNotExist()
    }

    @Test
    fun backFromHackerNewsArticleRestartsTheOriginalDiscussionLoad() {
        start(longDiscussion = true, interruptFirstDiscussion = true)
        compose.onNodeWithText("Ask").performClick()
        compose.onNodeWithText(story.title).performClick()
        compose.onNodeWithText("Read article").performClick()
        compose.onNodeWithText("Linked discussion body").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("A nested reply").assertIsDisplayed()
    }

    @Test
    fun backFromCommentLinkResumesPendingPageWithoutExpandingCollapsedThreads() {
        start(interruptFirstAppend = true)
        compose.onNodeWithText("Ask").performClick()
        compose.onNodeWithText(story.title).performClick()
        val list = compose.onNode(hasScrollToIndexAction())
        val collapse = hasContentDescription("Collapse thread by alice")
        val loadMore = hasText("Load more comments")
        list.performScrollToNode(collapse)
        compose.onNode(collapse).performClick()
        list.performScrollToNode(loadMore)
        compose.onNode(loadMore).performClick()
        compose.onNodeWithText("Load more comments").assertDoesNotExist()
        compose.onNodeWithText("A comment from page two").assertDoesNotExist()

        list.performScrollToNode(hasText("Follow the", substring = true))
        tapLink("Follow the", "linked discussion")
        val linkedBody = hasText("Linked discussion body")
        list.performScrollToNode(linkedBody)
        compose.onNode(linkedBody).assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()

        val pageTwo = hasText("A comment from page two")
        val expand = hasContentDescription("Expand thread by alice")
        list.performScrollToNode(pageTwo)
        compose.onNode(pageTwo).assertIsDisplayed()
        list.performScrollToNode(expand)
        compose.onNode(expand).assertIsDisplayed()
        compose.onNodeWithText("A nested reply").assertDoesNotExist()
    }

    @Test
    fun rendersPreformattedCodeAndKeepsInlineFormatting() {
        openLongDiscussion()
        val text = compose.onNode(hasText("first", substring = true), useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].single()
        val code = "  first()\n    second()"
        assertTrue(text.text.contains("Before\n$code\nAfter"))
        assertTrue(text.spanStyles.any {
            it.item.fontFamily == FontFamily.Monospace && text.text.substring(it.start, it.end) == code
        })
        assertTrue(text.spanStyles.any {
            it.item.fontStyle == FontStyle.Italic && text.text.substring(it.start, it.end) == "Before"
        })
        assertTrue(text.spanStyles.any {
            it.item.fontFamily == FontFamily.Monospace && text.text.substring(it.start, it.end) == "inline()"
        })
        tapLink("first()", "linked discussion")
        compose.onNodeWithText("Linked discussion body").assertIsDisplayed()
    }

    @Test
    fun longPressOffersCommentSharingWithoutCollapsing() {
        openLongDiscussion()
        compose.onNodeWithText("A root comment", substring = true, useUnmergedTree = true)
            .performTouchInput { longClick(topLeft + center / 3f) }
        compose.onNodeWithText("Share comment").assertIsDisplayed()
        compose.onNodeWithText("A nested reply").assertIsDisplayed()

        var chooser: Intent? = null
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_CHOOSER) return null
                chooser = intent
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.addMonitor(monitor)
        try {
            compose.onNodeWithText("Share comment").performClick()
            val shared = compose.runOnIdle {
                checkNotNull(IntentCompat.getParcelableExtra(
                    checkNotNull(chooser), Intent.EXTRA_INTENT, Intent::class.java,
                ))
            }
            assertEquals(Intent.ACTION_SEND, shared.action)
            assertEquals("text/plain", shared.type)
            assertEquals("https://news.ycombinator.com/item?id=2", shared.getStringExtra(Intent.EXTRA_TEXT))
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    private fun openLongDiscussion() {
        start(longDiscussion = true)
        compose.onNodeWithText("Ask").performClick()
        compose.onNodeWithText(story.title).performClick()
    }

    private fun tapLink(commentText: String, linkText: String) {
        val comment = compose.onNodeWithText(commentText, substring = true, useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        comment.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val offset = layout.layoutInput.text.text.indexOf(linkText)
        assertTrue(offset >= 0)
        comment.performTouchInput { click(layout.getBoundingBox(offset).center) }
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
    fun searchesByAuthorWithoutKeywordsAndClearsTheFilter() {
        start()
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithText("Author").performClick()
        compose.onNodeWithText("Username").performTextInput("Alice,comment")
        compose.onNodeWithText("Use letters, numbers, dashes or underscores.").assertIsDisplayed()
        compose.onNodeWithText("Apply").assertIsNotEnabled()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Author").performClick()
        compose.onNodeWithText("Username").performTextInput("  Alice  ")
        compose.onNodeWithText("Apply").performClick()
        waitForStory(story)
        compose.onNodeWithText("Alice").assertIsDisplayed()
        compose.onNodeWithText("Newest").performClick()
        waitForStory(newestStory)
        compose.onNodeWithContentDescription("Clear author").performClick()
        compose.onNodeWithText("Search Hacker News stories by keyword.").assertIsDisplayed()
        compose.onNodeWithText(newestStory.title).assertDoesNotExist()
    }

    @Test
    fun compactLandscapeKeepsSortTappableWhileEditingAtLargeFont() {
        val store = freshStore()
        val model = compose.runOnUiThread { HackersViewModel(fakeSource(), store) }
        compose.setContent {
            val landscape = Configuration(LocalConfiguration.current).apply {
                orientation = Configuration.ORIENTATION_LANDSCAPE
                screenHeightDp = 390
                fontScale = 2f
            }
            CompositionLocalProvider(
                LocalConfiguration provides landscape,
                LocalDensity provides Density(LocalDensity.current.density, landscape.fontScale),
            ) {
                Box(Modifier.height(116.dp)) { HackersApp(model) }
            }
        }

        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithText("Search Hacker News").assertIsFocused().performTextInput("terminal")
        compose.onNodeWithText("Newest").assertIsDisplayed().performTouchInput { click() }
        compose.onNodeWithText("Newest").assertIsSelected()
        compose.onNodeWithText("terminal").assertIsFocused()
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
        val source = fakeSource()
        val savedState = SavedStateHandle()
        val model = compose.runOnUiThread { mutableStateOf(HackersViewModel(source, store, savedState)) }
        compose.setContent { HackersApp(model.value) }
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithText("Newest").performClick()
        compose.onNodeWithText("Search Hacker News").performTextInput("terminal")
        compose.onNodeWithText("Search Hacker News").performImeAction()
        waitForStory(newestStory)
        compose.onNodeWithText(newestStory.title).performClick()
        compose.onNodeWithText("A root comment").assertIsDisplayed()

        compose.runOnIdle { model.value = HackersViewModel(source, store, savedState) }

        compose.onNodeWithText("A root comment").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Newest").assertIsSelected()
        compose.onNodeWithText("terminal").assertIsNotFocused()
        compose.onNodeWithText(newestStory.title).assertIsDisplayed()
        compose.runOnIdle { model.value = HackersViewModel(source, store, savedState) }
        compose.onNodeWithText("A root comment").assertDoesNotExist()
    }

    @Test
    fun returnsToBookmarksAfterRestoringADiscussion() {
        val store = freshStore().apply { update { it.copy(bookmarks = listOf(story), rememberCategory = false) } }
        val source = fakeSource()
        val savedState = SavedStateHandle()
        val model = compose.runOnUiThread { mutableStateOf(HackersViewModel(source, store, savedState)) }
        compose.setContent { HackersApp(model.value) }
        compose.onNodeWithText("Ask").performClick()
        compose.onNodeWithContentDescription("Bookmarks").performClick()
        compose.onNodeWithText(story.title).performClick()
        compose.onNodeWithText("A root comment").assertIsDisplayed()

        compose.runOnIdle { model.value = HackersViewModel(source, store, savedState) }

        compose.onNodeWithText("A root comment").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Bookmarks").assertIsDisplayed()
        compose.onNodeWithText(story.title).assertIsDisplayed()
        compose.onNodeWithContentDescription("Bookmarks").performClick()
        compose.onNodeWithText("Ask").assertIsSelected()
        compose.onNodeWithText(story.title).assertIsDisplayed()
    }

    @Test
    fun restoresTheActiveDiscussionAfterFollowingOrReturningFromACommentLink() {
        val store = freshStore()
        val source = fakeSource(longDiscussion = true)
        val savedState = SavedStateHandle()
        val model = compose.runOnUiThread { mutableStateOf(HackersViewModel(source, store, savedState)) }
        compose.setContent { HackersApp(model.value) }
        compose.onNodeWithText("Ask").performClick()
        compose.onNodeWithText(story.title).performClick()
        tapLink("A root comment", "linked discussion")
        compose.onNodeWithText("Linked discussion body").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()

        compose.runOnIdle { model.value = HackersViewModel(source, store, savedState) }
        tapLink("A root comment", "linked discussion")
        compose.onNodeWithText("Linked discussion body").assertIsDisplayed()

        compose.runOnIdle { model.value = HackersViewModel(source, store, savedState) }
        compose.onNodeWithText("Linked discussion body").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("A root comment", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Hackers").assertIsDisplayed()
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

            override suspend fun search(query: String, newest: Boolean, page: Int, author: String?) =
                SearchPage(emptyList(), null)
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
    fun selectsPoolFeedAfterActiveAndPaginatesWithNextCursor() {
        val page1 = (1L..12L).map { i ->
            Story(i, "Pool story $i", "https://example.org/pool/$i", "example.org", "alice", 10, 5, "1 hour ago")
        }
        val page2 = listOf(
            page1.last(),
            Story(13L, "Pool page two story", "https://example.org/pool/13", "example.org", "bob", 20, 3, "2 hours ago"),
        )
        val requests = mutableListOf<String>()
        val source = object : NewsSource {
            override suspend fun feed(url: String): FeedPage {
                requests += url
                return when (url) {
                    "$HN/pool" -> FeedPage(page1, "$HN/pool?next=12&n=31")
                    "$HN/pool?next=12&n=31" -> FeedPage(page2, null)
                    else -> FeedPage(listOf(story), null)
                }
            }

            override suspend fun discussion(url: String) = DiscussionPage(story, null, emptyList(), null)
            override suspend fun search(query: String, newest: Boolean, page: Int, author: String?) =
                SearchPage(emptyList(), null)
        }
        startWith(source)

        compose.onNodeWithText("Pool").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Active").assertIsDisplayed()
        val activeBounds = compose.onNodeWithText("Active").fetchSemanticsNode().boundsInRoot
        val poolBounds = compose.onNodeWithText("Pool").fetchSemanticsNode().boundsInRoot
        assertTrue(activeBounds.right <= poolBounds.left)

        compose.onNodeWithText("Pool").performClick()
        compose.onNodeWithText("Pool story 1").assertIsDisplayed()

        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Pool story 12"))
        compose.waitUntil(5_000) {
            runCatching { compose.onNodeWithText("Pool page two story").assertIsDisplayed() }.isSuccess
        }
        assertEquals(1, compose.onAllNodesWithText("Pool story 12").fetchSemanticsNodes().size)
        assertTrue("$HN/pool" in requests)
        assertTrue("$HN/pool?next=12&n=31" in requests)
    }

    @Test
    fun transientCommentPageFailuresRecoverWithoutManualRetry() {
        val pageOne = "$HN/item?id=${story.id}"
        val pageTwo = "$pageOne&p=2"
        val requests = mutableListOf<String>()
        val failures = mutableMapOf(pageOne to 1, pageTwo to 1)
        startWith(retryingSource(requests) { url ->
            if (failures.getOrDefault(url, 0) > 0) {
                failures[url] = failures.getValue(url) - 1
                if (url == pageOne) throw HttpStatusException("Service unavailable", 503, url)
                throw SocketException("Connection reset")
            }
            if (url == pageOne) threadHtml(2L to "A root comment", next = "item?id=${story.id}&amp;p=2")
            else threadHtml(5L to "A comment from page two")
        })

        compose.onNodeWithText("Ask").performClick()
        compose.onNodeWithText(story.title).performClick()
        waitForText("A root comment")
        compose.onNodeWithText("Couldn’t load this discussion.").assertDoesNotExist()

        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Load more comments"))
        compose.onNodeWithText("Load more comments").performClick()
        waitForText("A comment from page two")
        compose.onNodeWithText("Retry").assertDoesNotExist()
        compose.onNodeWithText("A root comment").assertExists()
        assertEquals(listOf(pageOne, pageOne, pageTwo, pageTwo), requests.toList())
    }

    @Test
    fun exhaustedCommentRetriesKeepTheManualRetry() {
        val requests = mutableListOf<String>()
        var outage = true
        startWith(retryingSource(requests) { url ->
            if (outage) throw HttpStatusException("Service unavailable", 503, url)
            threadHtml(2L to "A root comment")
        })

        compose.onNodeWithText("Ask").performClick()
        compose.onNodeWithText(story.title).performClick()
        waitForText("Couldn’t load this discussion.")
        assertEquals(3, requests.size)

        outage = false
        compose.onNodeWithText("Retry").performClick()
        waitForText("A root comment")
        assertEquals(4, requests.size)
    }

    private fun retryingSource(requests: MutableList<String>, respond: (String) -> String): NewsSource {
        val network = HackerNews({ url -> synchronized(requests) { requests += url }; respond(url) })
        return object : NewsSource {
            override suspend fun feed(url: String) = FeedPage(listOf(story).takeIf { url.endsWith("/ask") }.orEmpty(), null)
            override suspend fun discussion(url: String) = network.discussion(url)
            override suspend fun search(query: String, newest: Boolean, page: Int, author: String?) =
                SearchPage(emptyList(), null)
        }
    }

    private fun threadHtml(comment: Pair<Long, String>, next: String? = null) = """
        <table class="fatitem"><tr class="athing" id="${story.id}"><td><span class="titleline">
          <a href="item?id=${story.id}">${story.title}</a></span></td></tr></table>
        <table><tr class="athing comtr" id="${comment.first}"><td><span class="comhead">
          <a href="user?id=alice">alice</a></span><div class="commtext">${comment.second}</div></td></tr></table>
        ${next?.let { "<a class=\"morelink\" href=\"$it\">More</a>" }.orEmpty()}
    """

    private fun waitForText(text: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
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
            override suspend fun search(query: String, newest: Boolean, page: Int, author: String?) =
                SearchPage(emptyList(), null)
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
        failAskRefresh: Boolean = false,
        feedTail: List<Story> = emptyList(),
        longDiscussion: Boolean = false,
        interruptFirstDiscussion: Boolean = false,
        interruptFirstAppend: Boolean = false,
        initialSettings: UserSettings = UserSettings(),
        restoration: StateRestorationTester? = null,
        moreSearchResults: List<Story> = emptyList(),
    ): UserStore = startWith(
        fakeSource(
            failFirstDiscussion, failAskRefresh, feedTail,
            longDiscussion = longDiscussion,
            interruptFirstDiscussion = interruptFirstDiscussion,
            interruptFirstAppend = interruptFirstAppend,
            moreSearchResults = moreSearchResults,
        ),
        initialSettings,
        restoration,
    )

    private fun freshStore(): UserStore {
        val preferences = compose.activity.getSharedPreferences("instrumented", 0)
        preferences.edit().clear().commit()
        return UserStore(preferences)
    }

    private fun fakeSource(
        failFirstDiscussion: Boolean = false,
        failAskRefresh: Boolean = false,
        feedTail: List<Story> = emptyList(),
        longDiscussion: Boolean = false,
        interruptFirstDiscussion: Boolean = false,
        interruptFirstAppend: Boolean = false,
        moreSearchResults: List<Story> = emptyList(),
    ): NewsSource =
        object : NewsSource {
            private var shouldFail = failFirstDiscussion
            private var askRequests = 0
            private var shouldSuspend = interruptFirstDiscussion
            private var shouldSuspendAppend = interruptFirstAppend
            private val feedStory = if (interruptFirstDiscussion) story.copy(articleUrl = "$HN/item?id=10") else story
            private val nextPage = "$HN/item?id=${story.id}&p=2".takeIf { interruptFirstAppend }

            override suspend fun feed(url: String): FeedPage {
                if (!url.endsWith("/ask")) return FeedPage(emptyList(), null)
                val request = ++askRequests
                if (failAskRefresh && request == 2) throw IOException("Offline")
                val result = if (failAskRefresh && request > 2) feedStory.copy(title = "Updated terminal stories") else feedStory
                return FeedPage(listOf(result) + feedTail, null)
            }

            override suspend fun discussion(url: String): DiscussionPage {
                if (shouldFail) {
                    shouldFail = false
                    throw IOException("Offline")
                }
                if (itemId(url) == story.id && shouldSuspend) {
                    shouldSuspend = false
                    awaitCancellation()
                }
                if (url == nextPage) {
                    if (shouldSuspendAppend) {
                        shouldSuspendAppend = false
                        awaitCancellation()
                    }
                    return DiscussionPage(null, null,
                        listOf(Comment(5, 0, "carol", "now", "A comment from page two")), null)
                }
                if (longDiscussion || interruptFirstAppend) {
                    val link = "<a href=\"$HN/item?id=10\">linked discussion</a>"
                    val comments = if (itemId(url) == 10L) {
                        listOf(Comment(10, 0, "carol", "now", "Linked discussion body"))
                    } else if (interruptFirstAppend) {
                        listOf(
                            Comment(2, 0, "alice", "now", "A root comment"),
                            Comment(3, 1, "bob", "now", "A nested reply"),
                            Comment(4, 0, "carol", "now", "Follow the $link"),
                        )
                    } else {
                        listOf(
                            Comment(2, 0, "alice", "now", "A root comment with a $link"),
                            Comment(3, 1, "bob", "now", "A nested reply"),
                            Comment(4, 0, "carol", "now",
                                "<i>Before</i><pre><code>  first()\n    second()</code></pre>After <code>inline()</code> $link"),
                        ) + (20L..60L).map { id ->
                            Comment(id, 0, "carol", "now", if (id == 38L) "Further down is a $link" else "Comment $id")
                        }
                    }
                    val origin = story.takeIf { itemId(url) == it.id }
                    return DiscussionPage(origin, null, comments, nextPage.takeIf { origin != null })
                }
                return DiscussionPage(
                    story, null, listOf(
                        Comment(2, 0, "alice", "now", "A root comment"),
                        Comment(3, 1, "bob", "now", "A nested reply"),
                    ), null,
                )
            }

            override suspend fun search(query: String, newest: Boolean, page: Int, author: String?) =
                SearchPage(
                    if ((query == "terminal" && author == null) || (query.isEmpty() && author == "Alice")) {
                        listOf(if (newest) newestStory else story) + moreSearchResults
                    } else emptyList(),
                    null,
                )
        }

    private fun startWith(
        source: NewsSource,
        initialSettings: UserSettings = UserSettings(),
        restoration: StateRestorationTester? = null,
    ): UserStore {
        val store = freshStore().apply { update { initialSettings } }
        val model = compose.runOnUiThread { HackersViewModel(source, store) }
        if (restoration == null) compose.setContent { HackersApp(model) }
        else restoration.setContent { HackersApp(model) }
        return store
    }
}
