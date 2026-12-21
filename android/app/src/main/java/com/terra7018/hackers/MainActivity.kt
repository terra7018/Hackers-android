package com.terra7018.hackers

import android.content.Intent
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
        if (intent.action == Intent.ACTION_VIEW) {
            intent.dataString?.let(::itemId)?.let { model.openDiscussion(it) }
        }
    }
}
