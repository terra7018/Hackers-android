package com.terra7018.hackers

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

class WidgetConfigurationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        setResult(RESULT_CANCELED, result)
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider
        if (provider?.packageName != packageName ||
            provider.className !in setOf(StoriesWidget::class.java.name, BookmarksWidget::class.java.name)) {
            finish()
            return
        }
        val bookmarks = provider.className == BookmarksWidget::class.java.name
        val widgets = HomeWidgets(this)
        setContent {
            var source by rememberSaveable { mutableStateOf(widgets.source(id)) }
            var destination by rememberSaveable { mutableStateOf(widgets.destination(id)) }
            var order by rememberSaveable { mutableStateOf(widgets.order(id)) }
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            stringResource(if (bookmarks) R.string.widget_bookmarks else R.string.widget_stories),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        if (bookmarks) {
                            WidgetChoice(stringResource(R.string.widget_order), order, BookmarkOrder.entries,
                                BookmarkOrder::label) { order = it }
                        } else {
                            WidgetChoice(stringResource(R.string.widget_feed), source,
                                Category.entries.filter { it.path != null }, Category::label) { source = it }
                        }
                        WidgetChoice(stringResource(R.string.widget_destination), destination,
                            StoryDestination.entries, StoryDestination::label) { destination = it }
                        Button(onClick = {
                            widgets.configure(id, if (bookmarks) Category.BOOKMARKS else source, destination, order)
                            setResult(RESULT_OK, result)
                            finish()
                        }) { Text(stringResource(R.string.widget_save)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> WidgetChoice(
    label: String, selected: T, options: List<T>, title: (T) -> String, onSelected: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label)
        OutlinedButton(onClick = { expanded = true }) { Text(title(selected)) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(title(option)) }, onClick = {
                    onSelected(option)
                    expanded = false
                })
            }
        }
    }
}
