package com.terra7018.hackers

import com.google.gson.Gson
import java.time.LocalDate

internal data class WidgetFeedSnapshot(val startedAt: Long, val stories: List<Story>)

internal class WidgetFeedSnapshots(
    private val read: (String) -> String?,
    private val write: (String, String) -> Unit,
) {
    private val gson = Gson()

    fun load(category: Category): WidgetFeedSnapshot? = runCatching {
        gson.fromJson(read(category.name), WidgetFeedSnapshot::class.java)
            ?.takeIf { it.stories.isNotEmpty() }
    }.getOrNull()

    fun publish(category: Category, stories: List<Story>, startedAt: Long): Boolean = synchronized(lock) {
        if (category.path == null || stories.isEmpty() ||
            (load(category)?.startedAt ?: Long.MIN_VALUE) > startedAt) return@synchronized false
        write(category.name, gson.toJson(WidgetFeedSnapshot(startedAt, stories.distinctBy(Story::id))))
        true
    }

    private companion object {
        val lock = Any()
    }
}

internal enum class StoryDestination(val label: String) {
    DISCUSSION("Discussion"), ARTICLE("Article"),
}

internal fun storyDestination(story: Story?, requested: StoryDestination): StoryDestination =
    if (story?.articleUrl == null) StoryDestination.DISCUSSION else requested

internal fun widgetHeading(category: Category): String = when (category) {
    Category.TOP, Category.BEST, Category.NEW -> "${category.label} stories"
    Category.ASK, Category.SHOW -> "${category.label} HN"
    else -> category.label
}

internal val Story.widgetDomain get() = domain?.lowercase()

internal fun widgetRowCapacity(height: Float, fontScale: Float): Int =
    ((height - 60) / (60 * fontScale.coerceAtLeast(1f))).toInt().coerceIn(1, 4)

internal enum class BookmarkOrder(val label: String) {
    SHUFFLE("Shuffle"), RECENT("Recently saved"), OLDEST("Oldest first");

    fun arrange(stories: List<Story>, rotation: Long = LocalDate.now().toEpochDay()): List<Story> =
        when (this) {
            RECENT -> stories
            OLDEST -> stories.asReversed()
            SHUFFLE -> {
                if (stories.size < 2) stories else {
                    val shuffled = stories.sortedBy { it.id.toULong() * 0x9E3779B97F4A7C15uL }
                    val start = Math.floorMod(rotation, stories.size.toLong()).toInt()
                    shuffled.drop(start) + shuffled.take(start)
                }
            }
        }
}
