package com.terra7018.hackers

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryTapTest {
    private val linkedStory = Story(1, "Linked story", "https://example.com/", null, null, null, null, null)

    @Test
    fun linkedStoriesOpenArticlesOnlyWhenEnabled() {
        assertFalse(UserSettings().opensArticleOnTap(linkedStory))
        assertTrue(UserSettings(openArticlesByDefault = true).opensArticleOnTap(linkedStory))
    }

    @Test
    fun textStoriesAndLinksToHackerNewsDiscussionsStillOpenTheirOwnDiscussion() {
        val settings = UserSettings(openArticlesByDefault = true)

        assertFalse(settings.opensArticleOnTap(linkedStory.copy(articleUrl = null)))
        assertFalse(settings.opensArticleOnTap(linkedStory.copy(articleUrl = "$HN/item?id=2")))
    }
}
