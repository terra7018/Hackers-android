package com.terra7018.hackers

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import java.io.IOException
import java.io.UncheckedIOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class WidgetRefreshJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val running = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        running[params.jobId] = scope.launch {
            val widgets = HomeWidgets(this@WidgetRefreshJob)
            val categories = widgets.configuredStoryCategories()
            val source = HackerNews()
            for (category in categories) {
                val startedAt = System.currentTimeMillis()
                if (isFresh(widgets.feeds.load(category), startedAt)) continue
                try {
                    val page = source.feed("$HN/${category.path}")
                    widgets.publishFeed(category, page.stories, startedAt)
                } catch (_: IOException) {
                } catch (_: UncheckedIOException) {
                }
            }
            widgets.updateBookmarks()
            running.remove(params.jobId)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    internal companion object {
        private const val PERIODIC = 1201
        private const val IMMEDIATE = 1202
        private const val MINUTE = 60_000L

        private fun isFresh(snapshot: WidgetFeedSnapshot?, now: Long) =
            snapshot != null && now - snapshot.startedAt in 0 until 15 * MINUTE

        fun schedule(context: Context, widgets: HomeWidgets, refreshNow: Boolean = true) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            val categories = widgets.configuredStoryCategories()
            if (categories.isEmpty() && !widgets.hasConfiguredBookmarks()) {
                scheduler.cancel(PERIODIC)
                scheduler.cancel(IMMEDIATE)
                return
            }
            val component = ComponentName(context, WidgetRefreshJob::class.java)
            if (scheduler.getPendingJob(PERIODIC) == null) {
                scheduler.schedule(
                    JobInfo.Builder(PERIODIC, component)
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        .setPeriodic(30 * MINUTE)
                        .setPersisted(true)
                        .build(),
                )
            }
            val now = System.currentTimeMillis()
            if (refreshNow && categories.any { !isFresh(widgets.feeds.load(it), now) } &&
                scheduler.getPendingJob(IMMEDIATE) == null) {
                scheduler.schedule(
                    JobInfo.Builder(IMMEDIATE, component)
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        .build(),
                )
            }
        }
    }
}
