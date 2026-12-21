package com.terra7018.hackers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate

class StoriesWidget : HomeWidgetProvider()
class BookmarksWidget : HomeWidgetProvider()

abstract class HomeWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val widgets = HomeWidgets(context)
        ids.forEach(widgets::render)
        WidgetRefreshJob.schedule(context, widgets)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        options: Bundle,
    ) = HomeWidgets(context).render(id)

    override fun onDeleted(context: Context, ids: IntArray) {
        val widgets = HomeWidgets(context)
        widgets.removeConfigurations(ids)
        WidgetRefreshJob.schedule(context, widgets, refreshNow = false)
    }
}

internal data class WidgetTap(val category: Category, val storyId: Long, val destination: StoryDestination) {
    fun intent(context: Context) = Intent(ACTION, Uri.Builder().scheme("hackers-widget")
        .authority(category.name).appendPath(storyId.toString()).appendPath(destination.name).build(),
        context, MainActivity::class.java,
    ).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    companion object {
        private const val ACTION = "com.terra7018.hackers.OPEN_WIDGET_STORY"

        fun from(intent: Intent): WidgetTap? {
            if (intent.action != ACTION) return null
            val uri = intent.data ?: return null
            val parts = uri.pathSegments
            if (uri.scheme != "hackers-widget" || parts.size != 2) return null
            val category = Category.entries.firstOrNull { it.name == uri.authority } ?: return null
            val id = parts[0].toLongOrNull()?.takeIf { it > 0 } ?: return null
            val destination = StoryDestination.entries.firstOrNull { it.name == parts[1] } ?: return null
            return WidgetTap(category, id, destination)
        }
    }
}

internal class HomeWidgets(private val context: Context) {
    private val manager = AppWidgetManager.getInstance(context)
    private val configuration = context.getSharedPreferences("widget_configuration", Context.MODE_PRIVATE)
    private val snapshots = context.getSharedPreferences("widget_feeds", Context.MODE_PRIVATE)
    val feeds = WidgetFeedSnapshots({ snapshots.getString(it, null) }) { key, value ->
        snapshots.edit().putString(key, value).apply()
    }

    private fun ids(bookmarks: Boolean) = manager.getAppWidgetIds(
        ComponentName(context, if (bookmarks) BookmarksWidget::class.java else StoriesWidget::class.java),
    )

    fun source(id: Int): Category {
        val selected = configuration.getString("source_$id", null)
        return Category.entries.firstOrNull { it.name == selected }
            ?: if (id in ids(bookmarks = true)) Category.BOOKMARKS else Category.TOP
    }

    fun destination(id: Int): StoryDestination = StoryDestination.entries.firstOrNull {
        it.name == configuration.getString("destination_$id", null)
    } ?: StoryDestination.DISCUSSION

    fun order(id: Int): BookmarkOrder = BookmarkOrder.entries.firstOrNull {
        it.name == configuration.getString("order_$id", null)
    } ?: BookmarkOrder.SHUFFLE

    fun configure(id: Int, category: Category, destination: StoryDestination, order: BookmarkOrder) {
        configuration.edit()
            .putString("source_$id", category.name)
            .putString("destination_$id", destination.name)
            .putString("order_$id", order.name)
            .apply()
        render(id)
        WidgetRefreshJob.schedule(context, this)
    }

    fun removeConfigurations(ids: IntArray) {
        configuration.edit().apply {
            ids.forEach { remove("source_$it").remove("destination_$it").remove("order_$it").remove("rotation_$it") }
        }.apply()
    }

    fun configuredStoryCategories(): Set<Category> =
        ids(bookmarks = false).filter { configuration.contains("source_$it") }.map(::source).toSet()

    fun hasConfiguredBookmarks(): Boolean = ids(bookmarks = true).any { configuration.contains("source_$it") }

    fun publishFeed(category: Category, stories: List<Story>, startedAt: Long) {
        if (feeds.publish(category, stories, startedAt)) {
            ids(bookmarks = false).filter { source(it) == category }.forEach(::render)
        }
    }

    fun updateBookmarks() = ids(bookmarks = true).forEach(::render)

    fun findStory(tap: WidgetTap, bookmarks: List<Story>): Story? =
        (if (tap.category == Category.BOOKMARKS) bookmarks else feeds.load(tap.category)?.stories.orEmpty())
            .firstOrNull { it.id == tap.storyId }

    fun shuffle(id: Int) {
        if (id !in ids(bookmarks = true)) return
        val key = "rotation_$id"
        configuration.edit().putLong(key, configuration.getLong(key, 0) + 1).apply()
        render(id)
    }

    fun render(id: Int) {
        val category = source(id)
        val bookmarks = category == Category.BOOKMARKS
        val order = order(id)
        val stories = if (bookmarks) {
            val saved = UserStore(context.getSharedPreferences("hackers", Context.MODE_PRIVATE)).settings.value.bookmarks
            order.arrange(saved, LocalDate.now().toEpochDay() + configuration.getLong("rotation_$id", 0))
        } else feeds.load(category)?.stories.orEmpty()
        val options = manager.getAppWidgetOptions(id)
        val sizes = if (Build.VERSION.SDK_INT >= 31) {
            @Suppress("DEPRECATION")
            options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty()
        } else emptyList()
        val views = if (Build.VERSION.SDK_INT >= 31 && sizes.isNotEmpty()) {
            RemoteViews(sizes.associateWith { size -> renderAtHeight(id, category, order, stories, size.height) })
        } else {
            renderAtHeight(id, category, order, stories,
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 168).toFloat())
        }
        manager.updateAppWidget(id, views)
    }

    private fun renderAtHeight(
        id: Int, category: Category, order: BookmarkOrder, stories: List<Story>, height: Float,
    ): RemoteViews {
        val bookmarks = category == Category.BOOKMARKS
        val views = RemoteViews(context.packageName, R.layout.home_widget)
        views.setTextViewText(R.id.widget_heading, when (category) {
            Category.TOP, Category.BEST, Category.NEW -> "${category.label} stories"
            Category.ASK, Category.SHOW -> "${category.label} HN"
            else -> category.label
        })
        val configure = Intent(context, WidgetConfigurationActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        views.setOnClickPendingIntent(R.id.widget_heading, PendingIntent.getActivity(context, id, configure, FLAGS))
        val canShuffle = bookmarks && order == BookmarkOrder.SHUFFLE && stories.size > 1
        views.setViewVisibility(R.id.widget_shuffle, if (canShuffle) View.VISIBLE else View.GONE)
        if (canShuffle) {
            val shuffle = Intent(context, ShuffleWidgetBookmarks::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            views.setOnClickPendingIntent(R.id.widget_shuffle, PendingIntent.getBroadcast(context, id, shuffle, FLAGS))
        }
        views.removeAllViews(R.id.widget_rows)
        views.setViewVisibility(R.id.widget_empty, if (stories.isEmpty()) View.VISIBLE else View.GONE)
        views.setTextViewText(R.id.widget_empty, context.getString(
            if (bookmarks) R.string.widget_no_bookmarks else R.string.widget_no_stories,
        ))

        val count = widgetRowCapacity(height, context.resources.configuration.fontScale)
        val destination = destination(id)
        stories.take(count).forEachIndexed { index, story ->
            val row = RemoteViews(context.packageName, R.layout.home_widget_row)
            row.setViewVisibility(R.id.widget_divider, if (index == 0) View.GONE else View.VISIBLE)
            row.setTextViewText(R.id.widget_title, story.title)
            val details = listOfNotNull(
                story.widgetDomain,
                story.score?.let { "$it pt" },
                story.commentCount?.let { context.getString(R.string.widget_comments, it) },
            ).joinToString(" · ")
            row.setTextViewText(R.id.widget_details, details)
            row.setViewVisibility(R.id.widget_details, if (details.isEmpty()) View.GONE else View.VISIBLE)
            val tap = WidgetTap(category, story.id, destination).intent(context)
            row.setOnClickPendingIntent(R.id.widget_story, PendingIntent.getActivity(context, 0, tap, FLAGS))
            views.addView(R.id.widget_rows, row)
        }
        return views
    }

    private companion object {
        const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}

class ShuffleWidgetBookmarks : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        HomeWidgets(context).shuffle(intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))
    }
}
