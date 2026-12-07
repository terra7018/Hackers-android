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
    private val model by lazy {
        ViewModelProvider(this, viewModelFactory {
            initializer {
                val savedState = MutableCreationExtras(this).apply {
                    set(DEFAULT_ARGS_KEY, Bundle.EMPTY)
                }.createSavedStateHandle()
                HackersViewModel(
                    HackerNews(),
                    UserStore(getSharedPreferences("hackers", MODE_PRIVATE)),
                    savedState,
                )
            }
        })[HackersViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleLink(intent)
        setContent { HackersApp(model) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    private fun handleLink(intent: Intent) {
        if (intent.action == Intent.ACTION_VIEW) {
            intent.dataString?.let(::itemId)?.let { model.openDiscussion(it) }
        }
    }
}
