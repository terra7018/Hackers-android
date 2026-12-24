package com.terra7018.hackers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CollapsedThreadsStoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun manualChoicesSurviveReopeningTheStore() {
        val file = File(folder.root, "collapse.json")
        val store = CollapsedThreadsStore(file)
        assertTrue(store.choices(1).isEmpty())

        store.setCollapsed(true, commentId = 10, storyId = 1)
        store.setCollapsed(true, commentId = 11, storyId = 1)
        store.setCollapsed(false, commentId = 10, storyId = 1)
        store.setCollapsed(true, commentId = 10, storyId = 2)

        val reopened = CollapsedThreadsStore(file)
        assertEquals(mapOf(10L to false, 11L to true), reopened.choices(1))
        assertEquals(mapOf(10L to true), reopened.choices(2))
    }

    @Test
    fun keepsTheLastTwoHundredUpdatedStories() {
        val file = File(folder.root, "collapse.json")
        val store = CollapsedThreadsStore(file)
        for (storyId in 1L..200L) store.setCollapsed(true, commentId = 10, storyId = storyId)
        assertEquals(mapOf(10L to true), store.choices(2))

        store.setCollapsed(false, commentId = 10, storyId = 1)
        store.setCollapsed(true, commentId = 11, storyId = 201)

        val reopened = CollapsedThreadsStore(file)
        assertTrue(reopened.choices(2).isEmpty())
        for (storyId in 3L..200L) assertEquals(mapOf(10L to true), reopened.choices(storyId))
        assertEquals(mapOf(10L to false), reopened.choices(1))
        assertEquals(mapOf(11L to true), reopened.choices(201))
    }

    @Test
    fun recoversFromCorruptJson() {
        val file = folder.newFile().apply { writeText("[not JSON") }
        val store = CollapsedThreadsStore(file)
        assertTrue(store.choices(1).isEmpty())

        store.setCollapsed(true, commentId = 10, storyId = 1)

        assertEquals(mapOf(10L to true), CollapsedThreadsStore(file).choices(1))
    }

    @Test
    fun unwritablePathIsIgnored() {
        val directory = folder.newFolder()
        val store = CollapsedThreadsStore(directory)

        store.setCollapsed(true, commentId = 10, storyId = 1)

        assertTrue(store.choices(1).isEmpty())
        assertTrue(directory.isDirectory)
    }

    @Test
    fun ignoresNonPositiveIds() {
        val store = CollapsedThreadsStore(File(folder.root, "collapse.json"))
        store.setCollapsed(true, commentId = 0, storyId = 1)
        store.setCollapsed(true, commentId = -1, storyId = 1)
        store.setCollapsed(true, commentId = 10, storyId = 0)
        store.setCollapsed(true, commentId = 10, storyId = -1)

        assertTrue(store.choices(1).isEmpty())
        assertTrue(store.choices(0).isEmpty())
        assertTrue(store.choices(-1).isEmpty())
    }

    @Test
    fun revealsOnlyTheTargetAndItsAncestorsWithoutChangingSavedChoices() {
        val store = CollapsedThreadsStore(File(folder.root, "collapse.json"))
        val comments = listOf(
            Comment(10, 0, null, null, ""),
            Comment(11, 1, null, null, ""),
            Comment(12, 2, null, null, ""),
            Comment(13, 1, null, null, ""),
            Comment(14, 3, null, null, ""),
            Comment(15, 0, null, null, ""),
        )
        comments.forEach { store.setCollapsed(true, commentId = it.id, storyId = 1) }
        val saved = store.choices(1).filterValues { it }.keys

        assertEquals(setOf(11L, 12L, 15L), revealComment(comments, saved, targetId = 14))
        assertEquals(saved, revealComment(comments, saved, targetId = 99))
        assertEquals(saved, revealComment(emptyList(), saved, targetId = 14))
        assertEquals(comments.associate { it.id to true }, store.choices(1))
    }
}
