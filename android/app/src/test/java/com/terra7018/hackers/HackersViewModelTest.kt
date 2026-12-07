package com.terra7018.hackers

import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class HackersViewModelTest {
    @Test
    fun failedDiscussionStaysUnreadAndSuccessfulRetryMarksItRead() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val preferences = mock(SharedPreferences::class.java)
            val editor = mock(SharedPreferences.Editor::class.java)
            `when`(preferences.edit()).thenReturn(editor)
            `when`(editor.putString(anyString(), anyString())).thenReturn(editor)
            val store = UserStore(preferences)
            val story = Story(42, "Story", null, null, null, null, 0, null)
            var attempts = 0
            val source = object : NewsSource {
                override suspend fun feed(url: String) = FeedPage(listOf(story), null)
                override suspend fun search(query: String, newest: Boolean, page: Int) =
                    SearchPage(emptyList(), null)

                override suspend fun discussion(url: String): DiscussionPage {
                    if (++attempts == 1) throw IOException("Offline")
                    return DiscussionPage(story, null, emptyList(), null)
                }
            }
            val model = HackersViewModel(source, store)

            model.openDiscussion(story.id, story)
            assertTrue(store.settings.value.readStories.isEmpty())
            advanceUntilIdle()
            assertTrue(requireNotNull(model.discussion).comments.error)
            assertTrue(store.settings.value.readStories.isEmpty())
            verify(preferences, never()).edit()

            model.loadDiscussion()
            advanceUntilIdle()
            assertEquals(2, attempts)
            assertFalse(requireNotNull(model.discussion).comments.error)
            assertEquals(setOf(story.id), store.settings.value.readStories)
            verify(editor).apply()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
