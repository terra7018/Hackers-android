package com.terra7018.hackers

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.io.File

class MainActivity : ComponentActivity() {
    private val widgets by lazy { HomeWidgets(applicationContext) }
    private val model by lazy {
        ViewModelProvider(this, viewModelFactory {
            initializer {
                val savedState = MutableCreationExtras(this).apply {
                    set(DEFAULT_ARGS_KEY, Bundle.EMPTY)
                }.createSavedStateHandle()
                HackersViewModel(
                    HackerNews(),
                    UserStore(getSharedPreferences("hackers", MODE_PRIVATE), widgets::updateBookmarks),
                    savedState,
                    widgets::publishFeed,
                    collapsedThreads = CollapsedThreadsStore(File(applicationContext.filesDir, "collapsed_threads.json")),
                )
            }
        })[HackersViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleLink(intent)
        setContent { HackersApp(model) }
        WidgetRefreshJob.schedule(this, widgets)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    private fun handleLink(intent: Intent) {
        val tap = WidgetTap.from(intent)
        if (tap != null) {
            val story = widgets.findStory(tap, model.store.settings.value.bookmarks)
            model.openWidgetStory(tap.storyId, story, tap.destination)
            return
        }
        model.handleDiscussionIntent(intent)
    }
}

private const val OPEN_CUSTOM_TAB_DISCUSSION = "com.terra7018.hackers.OPEN_CUSTOM_TAB_DISCUSSION"

internal fun Context.customTabDiscussionIntent(url: String) =
    Intent(OPEN_CUSTOM_TAB_DISCUSSION, Uri.parse(url), this, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)

internal fun HackersViewModel.handleDiscussionIntent(intent: Intent) {
    when (intent.action) {
        OPEN_CUSTOM_TAB_DISCUSSION -> intent.dataString?.let(::itemId)?.let { pushDiscussion(it) }
        Intent.ACTION_VIEW -> intent.dataString?.let(::itemId)?.let { openDiscussion(it) }
    }
}
