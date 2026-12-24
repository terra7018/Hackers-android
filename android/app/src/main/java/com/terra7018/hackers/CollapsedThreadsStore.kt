package com.terra7018.hackers

import com.google.gson.GsonBuilder
import com.google.gson.Strictness
import com.google.gson.reflect.TypeToken
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.concurrent.Executors

class CollapsedThreadsStore(private val file: File) {
    private data class StoryChoices(val id: Long, val choices: Map<Long, Boolean?>?)

    fun choices(storyId: Long): Map<Long, Boolean> {
        if (storyId <= 0) return emptyMap()
        return try {
            io.submit<Map<Long, Boolean>> { read()[storyId].orEmpty() }.get()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            emptyMap()
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun setCollapsed(collapsed: Boolean, commentId: Long, storyId: Long) {
        if (storyId <= 0 || commentId <= 0) return
        io.execute {
            try {
                val history = read()
                val choices = history.remove(storyId).orEmpty() + (commentId to collapsed)
                history[storyId] = choices
                write(history.entries.toList().takeLast(200).map { StoryChoices(it.key, it.value) })
            } catch (_: Exception) {
                // Storage failures must not interrupt reading.
            }
        }
    }

    private fun read(): LinkedHashMap<Long, Map<Long, Boolean>> = try {
        val stories = file.bufferedReader().use { gson.fromJson<List<StoryChoices?>>(it, historyType) }
        linkedMapOf<Long, Map<Long, Boolean>>().apply {
            for (story in stories.orEmpty()) {
                require(story != null && story.id > 0 && !containsKey(story.id))
                put(story.id, requireNotNull(story.choices).mapValues { (id, choice) ->
                    require(id > 0)
                    requireNotNull(choice)
                })
            }
        }
    } catch (_: Exception) {
        linkedMapOf()
    }

    private fun write(history: List<StoryChoices>) {
        val destination = file.absoluteFile.toPath()
        Files.createDirectories(destination.parent)
        val temporary = Files.createTempFile(destination.parent, "collapsed_threads", ".tmp")
        try {
            Files.newBufferedWriter(temporary).use { gson.toJson(history, historyType, it) }
            Files.move(temporary, destination, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private companion object {
        val io = Executors.newSingleThreadExecutor()
        val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()
        val historyType = object : TypeToken<List<StoryChoices?>>() {}.type
    }
}
