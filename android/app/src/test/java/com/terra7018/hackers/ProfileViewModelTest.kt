package com.terra7018.hackers

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ProfileViewModelTest {
    @Test
    fun sortAndTabsKeepIndependentPagesAndRefreshOnlyActiveHistory() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val source = Fixture()
        try {
            val model = ProfileViewModel("alice", source, scope)
            assertEquals(listOf("profile", "NEWEST:0"), source.requests)
            model.loadPosts(append = true)
            assertEquals(listOf(1L, 2L), model.posts.page.items.map(Story::id))
            model.selectSort(ProfilePostSort.POPULAR)
            assertEquals(listOf(10L), model.posts.page.items.map(Story::id))
            model.selectTab(ProfileTab.COMMENTS)
            model.loadComments(append = true)
            assertEquals(listOf(20L, 21L), model.comments.page.items.map(ProfileComment::id))
            source.fail = true
            model.refresh()
            assertTrue(model.comments.page.refreshError)
            assertEquals(listOf(20L, 21L), model.comments.page.items.map(ProfileComment::id))
            source.fail = false
            model.refresh()
            assertEquals(listOf(20L), model.comments.page.items.map(ProfileComment::id))
            assertEquals(listOf("profile", "comments:0"), source.requests.takeLast(2))
            model.selectTab(ProfileTab.POSTS)
            model.selectSort(ProfilePostSort.NEWEST)
            assertEquals(listOf(1L, 2L), model.posts.page.items.map(Story::id))
            assertEquals("comments:0", source.requests.last())
        } finally {
            scope.cancel()
        }
    }

    private class Fixture : ProfileSource {
        val requests = mutableListOf<String>()
        var fail = false

        override suspend fun publicProfile(username: String): PublicProfile {
            requests.add("profile")
            return PublicProfile(username, "", 3, "October 9, 2006")
        }

        override suspend fun profilePosts(username: String, sort: ProfilePostSort, page: Int): SearchPage {
            requests.add("${sort.name}:$page")
            val base = if (sort == ProfilePostSort.NEWEST) 1L else 10L
            return SearchPage((base..base + page).map {
                Story(it, "Story $it", null, null, username, null, null, null)
            }, (page + 1).takeIf { page == 0 })
        }

        override suspend fun profileComments(username: String, page: Int): ProfileCommentsPage {
            requests.add("comments:$page")
            if (fail) throw IOException()
            return ProfileCommentsPage(
                listOf(ProfileComment(20L + page, 1, "Story 1", "Comment", null)),
                (page + 1).takeIf { page == 0 },
            )
        }
    }
}
