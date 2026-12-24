package com.terra7018.hackers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetContentTest {
    private fun story(id: Long, url: String? = "https://EXAMPLE.org/article") =
        Story(id, "Story $id", url, "EXAMPLE.org", null, id.toInt(), null, null)

    @Test
    fun firstPageSnapshotsRoundTripAndKeepFeedOrder() {
        val disk = mutableMapOf<String, String>()
        val store = WidgetFeedSnapshots(disk::get) { key, value -> disk[key] = value }
        val firstPage = listOf(story(3), story(1), story(3), story(9))

        assertTrue(store.publish(Category.ASK, firstPage, 123))
        assertEquals(WidgetFeedSnapshot(123, firstPage.distinctBy(Story::id)), store.load(Category.ASK))
        assertNull(store.load(Category.TOP))
        assertFalse(store.publish(Category.ASK, emptyList(), 456))
        assertFalse(store.publish(Category.ASK, listOf(story(6)), 122))
        assertFalse(store.publish(Category.BOOKMARKS, firstPage, 456))
        assertEquals(listOf(3L, 1L, 9L), store.load(Category.ASK)?.stories?.map(Story::id))
    }

    @Test
    fun corruptSnapshotDoesNotPreventRepublishing() {
        val disk = mutableMapOf("SHOW" to "not JSON")
        val store = WidgetFeedSnapshots(disk::get) { key, value -> disk[key] = value }
        assertNull(store.load(Category.SHOW))
        assertTrue(store.publish(Category.SHOW, listOf(story(4)), 123))
        assertEquals(listOf(story(4)), store.load(Category.SHOW)?.stories)
    }

    @Test
    fun bookmarkOrderUsesSavedOrderOrStableRotation() {
        val saved = listOf(story(3), story(1), story(9))
        assertEquals(saved, BookmarkOrder.RECENT.arrange(saved, 1))
        assertEquals(saved.reversed(), BookmarkOrder.OLDEST.arrange(saved, 1))
        val shuffled = BookmarkOrder.SHUFFLE.arrange(saved, 1)
        assertEquals(saved.toSet(), shuffled.toSet())
        assertEquals(shuffled, BookmarkOrder.SHUFFLE.arrange(saved, 1))
        assertEquals(shuffled.drop(1) + shuffled.first(), BookmarkOrder.SHUFFLE.arrange(saved, 2))
        assertTrue(BookmarkOrder.SHUFFLE.arrange(emptyList(), 1).isEmpty())
    }

    @Test
    fun displayDomainIsLowercase() {
        assertEquals("example.org", story(1).widgetDomain)
        assertNull(story(1).copy(domain = null).widgetDomain)
    }

    @Test
    fun rowCapacityUsesAvailableHeightAndFontScale() {
        assertEquals(1, widgetRowCapacity(96f, 1f))
        assertEquals(2, widgetRowCapacity(180f, 1f))
        assertEquals(4, widgetRowCapacity(344f, 1f))
        assertEquals(2, widgetRowCapacity(344f, 2f))
    }

    @Test
    fun routesOnlyCachedLinkStoriesToArticle() {
        val article = story(1)
        val text = story(2, null)
        assertEquals(StoryDestination.ARTICLE, storyDestination(article, StoryDestination.ARTICLE))
        assertEquals(StoryDestination.DISCUSSION, storyDestination(article, StoryDestination.DISCUSSION))
        assertEquals(StoryDestination.DISCUSSION, storyDestination(text, StoryDestination.ARTICLE))
        assertEquals(StoryDestination.DISCUSSION, storyDestination(null, StoryDestination.ARTICLE))
    }

    @Test
    fun poolFeedIsConfigurablePublishesSnapshotsAndUsesPoolHeading() {
        val configurable = Category.entries.filter { it.path != null }
        assertEquals(Category.POOL, configurable[configurable.indexOf(Category.ACTIVE) + 1])

        val disk = mutableMapOf<String, String>()
        val store = WidgetFeedSnapshots(disk::get) { key, value -> disk[key] = value }
        val stories = listOf(story(10), story(11))
        assertTrue(store.publish(Category.POOL, stories, 500))
        assertEquals(WidgetFeedSnapshot(500, stories), store.load(Category.POOL))

        assertEquals("Top stories", widgetHeading(Category.TOP))
        assertEquals("Ask HN", widgetHeading(Category.ASK))
        assertEquals("Active", widgetHeading(Category.ACTIVE))
        assertEquals("Pool", widgetHeading(Category.POOL))
        assertEquals("Jobs", widgetHeading(Category.JOBS))
        assertEquals("Bookmarks", widgetHeading(Category.BOOKMARKS))
    }
}
