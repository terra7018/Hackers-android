package com.terra7018.hackers

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

@Composable
fun FeedScreen(
    model: HackersViewModel,
    settings: UserSettings,
    modifier: Modifier,
    openStory: (Story) -> Unit,
    openArticle: (Story) -> Unit,
) {
    val category = model.category
    Column(modifier) {
        if (category == Category.BOOKMARKS) {
            Text(
                "Bookmarks", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, modifier = Modifier.padding(20.dp, 12.dp),
            )
        } else {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Category.entries.filter { it.path != null }.forEach {
                    FilterChip(
                        selected = it == category,
                        onClick = { model.selectCategory(it) },
                        label = { Text(it.label) },
                    )
                }
            }
            when (model.feedRefresh) {
                FeedRefresh.IDLE -> Unit
                FeedRefresh.LOADING -> LinearProgressIndicator(Modifier.fillMaxWidth())
                FeedRefresh.FAILED -> Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Couldn’t refresh. Showing previously loaded stories.",
                        Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { model.loadFeed() }) { Text("Retry") }
                }
            }
        }
        key(category, model.feedRefreshVersion) {
            StoryList(
                if (category == Category.BOOKMARKS) Page<Story, String>(items = settings.bookmarks) else model.feed,
                settings, openStory, openArticle, model::loadFeed,
                if (category == Category.BOOKMARKS) "No bookmarks yet. Save a story from its discussion." else "No stories in this feed.",
                canLoadMore = model.feedRefresh != FeedRefresh.LOADING,
            )
        }
    }
}

@Composable
fun SearchScreen(
    model: HackersViewModel,
    settings: UserSettings,
    modifier: Modifier,
    openStory: (Story) -> Unit,
    openArticle: (Story) -> Unit,
) {
    var input by rememberSaveable { mutableStateOf(model.searchQuery) }
    val focus = LocalFocusManager.current
    fun submit() {
        if (input.isNotBlank()) {
            focus.clearFocus()
            model.search(input)
        }
    }
    Column(modifier) {
        Row(
            Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                input, { input = it },
                modifier = Modifier.weight(1f),
                label = { Text("Search Hacker News") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
            )
            Button(onClick = ::submit, enabled = input.isNotBlank()) { Text("Search") }
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false to "Popular", true to "Newest").forEach { (newest, label) ->
                FilterChip(
                    selected = newest == model.newestFirst,
                    onClick = { model.search(model.searchQuery, newest) },
                    label = { Text(label) },
                )
            }
        }
        key(model.searchQuery, model.newestFirst) {
            StoryList(
                model.searchResults, settings, openStory, openArticle,
                { append -> model.search(model.searchQuery, append = append) },
                if (model.searchQuery.isEmpty()) "Search Hacker News stories by keyword." else "No matching stories.",
            )
        }
    }
}

@Composable
private fun StoryList(
    page: Page<Story, *>,
    settings: UserSettings,
    openStory: (Story) -> Unit,
    openArticle: (Story) -> Unit,
    load: (Boolean) -> Unit,
    empty: String,
    canLoadMore: Boolean = true,
) {
    if (page.items.isEmpty()) {
        when {
            page.loading -> Loading(Modifier.fillMaxSize())
            page.error -> Failure("Couldn’t load stories.", { load(false) }, Modifier.fillMaxSize())
            else -> EmptyMessage(empty, Modifier.fillMaxSize())
        }
        return
    }

    LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
        items(page.items, key = Story::id) { story ->
            StoryEntry(
                story, settings.compact, settings.dimRead && story.id in settings.readStories,
                { openStory(story) }, { openArticle(story) },
            )
            HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.surfaceVariant)
        }
        if (canLoadMore && (page.loading || page.error || page.next != null)) {
            item { PageFooter(page, "Load more stories") { load(true) } }
        }
    }
}

@Composable
private fun StoryEntry(
    story: Story,
    compact: Boolean,
    read: Boolean,
    openStory: () -> Unit,
    openArticle: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Open discussion", onClick = openStory)
            .padding(start = 20.dp, end = 20.dp, top = if (compact) 10.dp else 16.dp, bottom = 7.dp),
    ) {
        story.domain?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Text(
            story.title,
            style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (read) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 3.dp),
        )
        if (!compact) {
            val metadata = story.metadata()
            if (metadata.isNotEmpty()) {
                Text(
                    metadata, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small,
                modifier = Modifier.padding(vertical = 8.dp),
            ) {
                Text(
                    story.commentCount?.let { if (it == 1) "1 comment" else "$it comments" } ?: "Discussion",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            if (story.articleUrl != null) TextButton(onClick = openArticle) { Text("Read article") }
        }
    }
}

fun Story.metadata() = listOfNotNull(score?.let { if (it == 1) "1 point" else "$it points" }, author, age)
    .joinToString(" · ")

@Composable
fun PageFooter(page: Page<*, *>, label: String, load: () -> Unit) {
    when {
        page.loading -> Loading(Modifier.fillMaxWidth().padding(16.dp))
        page.error -> Failure("Couldn’t load more.", load, Modifier.fillMaxWidth())
        page.next != null -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextButton(onClick = load) { Text(label) }
        }
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun EmptyMessage(message: String, modifier: Modifier = Modifier) {
    Box(modifier.padding(24.dp), contentAlignment = Alignment.Center) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun Failure(message: String, retry: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = retry) { Text("Retry") }
        }
    }
}
