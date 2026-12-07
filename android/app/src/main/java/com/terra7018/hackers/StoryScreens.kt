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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

@Composable
fun FeedScreen(
    model: HackersViewModel,
    settings: UserSettings,
    listStates: Map<Category, LazyListState>,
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
        }
        key(category) {
            StoryList(
                page = if (category == Category.BOOKMARKS) Page<Story, String>(items = settings.bookmarks) else model.feed,
                settings = settings,
                listState = listStates.getValue(category),
                openStory = openStory,
                openArticle = openArticle,
                toggleBookmark = model::toggleBookmark,
                load = model::loadFeed,
                onRefresh = if (category == Category.BOOKMARKS) null else ({ model.loadFeed() }),
                empty = if (category == Category.BOOKMARKS) "No bookmarks yet. Save stories using the heart icon." else "No stories in this feed.",
            )
        }
    }
}

@Composable
fun SearchScreen(
    model: HackersViewModel,
    settings: UserSettings,
    listState: LazyListState,
    modifier: Modifier,
    openStory: (Story) -> Unit,
    openArticle: (Story) -> Unit,
    autoFocus: Boolean,
    onSearchFocusChanged: (Boolean) -> Unit,
) {
    val query = model.searchQuery.trim()
    val focus = LocalFocusManager.current
    val windowInfo = LocalWindowInfo.current
    val searchField = remember { FocusRequester() }
    val focusOnEntry = remember { autoFocus }
    var fieldFocused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (focusOnEntry) {
            snapshotFlow { windowInfo.isWindowFocused }.first { it }
            searchField.requestFocus()
        }
    }
    Column(modifier.imePadding()) {
        OutlinedTextField(
            model.searchQuery, model::updateSearchQuery,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .focusRequester(searchField).onFocusChanged {
                    if (fieldFocused != it.isFocused) {
                        fieldFocused = it.isFocused
                        if (windowInfo.isWindowFocused) onSearchFocusChanged(fieldFocused)
                    }
                },
            label = { Text("Search Hacker News") },
            trailingIcon = if (model.searchQuery.isNotEmpty()) {
                {
                    IconButton(onClick = {
                        model.updateSearchQuery("")
                        searchField.requestFocus()
                    }) { Icon(Icons.Filled.Close, "Clear search") }
                }
            } else null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        )
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false to "Popular", true to "Newest").forEach { (newest, label) ->
                FilterChip(
                    selected = newest == model.newestFirst,
                    onClick = { model.updateSearchSort(newest) },
                    label = { Text(label) },
                )
            }
        }
        key(query, model.newestFirst) {
            StoryList(
                page = model.searchResults,
                settings = settings,
                listState = listState,
                openStory = openStory,
                openArticle = openArticle,
                toggleBookmark = model::toggleBookmark,
                load = model::loadSearch,
                onRefresh = null,
                empty = if (query.isEmpty()) "Search Hacker News stories by keyword." else "No matching stories.",
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StoryList(
    page: Page<Story, *>,
    settings: UserSettings,
    listState: LazyListState = rememberLazyListState(),
    openStory: (Story) -> Unit,
    openArticle: (Story) -> Unit,
    toggleBookmark: (Story) -> Unit,
    load: (Boolean) -> Unit,
    onRefresh: (() -> Unit)?,
    empty: String,
) {
    val content: @Composable () -> Unit = {
        if (page.items.isEmpty()) {
            when {
                page.loading -> Loading(Modifier.fillMaxSize())
                page.error -> Failure("Couldn’t load stories.", { load(false) }, Modifier.fillMaxSize())
                else -> EmptyMessage(empty, Modifier.fillMaxSize())
            }
        } else {
            val currentPage by rememberUpdatedState(page)
            val currentLoad by rememberUpdatedState(load)
            LaunchedEffect(listState) {
                snapshotFlow {
                    val info = listState.layoutInfo
                    val total = info.totalItemsCount
                    val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
                    val nearEnd = total > 0 && lastVisible >= total - 4
                    Triple(total, currentPage.next, nearEnd)
                }.distinctUntilChanged().collect { (_, _, nearEnd) ->
                    val latest = currentPage
                    if (nearEnd && latest.next != null && !latest.loading && !latest.refreshing && !latest.error) {
                        currentLoad(true)
                    }
                }
            }

            Column(Modifier.fillMaxSize()) {
                if (page.refreshError) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Couldn’t refresh stories.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { load(false) }) { Text("Retry") }
                        }
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(bottom = 12.dp),
                ) {
                    val bookmarkedIds = settings.bookmarks.mapTo(mutableSetOf(), Story::id)
                    items(page.items, key = Story::id) { story ->
                        StoryEntry(
                            story, settings.compact, story.id in settings.readStories, settings.dimRead,
                            story.id in bookmarkedIds, { openStory(story) }, { openArticle(story) }, { toggleBookmark(story) },
                        )
                        HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.surfaceVariant)
                    }
                    if (page.loading || page.error || page.next != null) {
                        item(key = "page-footer") { PageFooter(page, "Load more stories") { load(true) } }
                    }
                }
            }
        }
    }

    if (onRefresh != null) {
        PullToRefreshBox(
            isRefreshing = page.refreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            content()
        }
    } else {
        content()
    }
}

@Composable
private fun StoryEntry(
    story: Story,
    compact: Boolean,
    read: Boolean,
    dimRead: Boolean,
    bookmarked: Boolean,
    openStory: () -> Unit,
    openArticle: () -> Unit,
    toggleBookmark: () -> Unit,
) {
    val dimmed = read && dimRead
    Column(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Open discussion", onClick = openStory)
            .alpha(if (dimmed) 0.55f else 1f)
            .semantics {
                if (dimRead) stateDescription = if (read) "Read, dimmed" else "Unread"
            }
            .padding(start = 20.dp, end = 20.dp, top = if (compact) 10.dp else 16.dp, bottom = 7.dp),
    ) {
        val compactInfo = if (compact) story.compactMetadata() else ""
        if (story.domain != null || compactInfo.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                story.domain?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                if (compactInfo.isNotEmpty()) {
                    val prefix = if (story.domain != null) "· " else ""
                    Text(
                        "$prefix$compactInfo",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Text(
            story.title,
            style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (story.articleUrl != null) TextButton(onClick = openArticle) { Text("Read article") }
                IconButton(onClick = toggleBookmark) {
                    Icon(
                        if (bookmarked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        if (bookmarked) "Remove bookmark" else "Bookmark",
                    )
                }
            }
        }
    }
}

fun Story.metadata() = listOfNotNull(score?.let { if (it == 1) "1 point" else "$it points" }, author, age)
    .joinToString(" · ")

private fun Story.compactMetadata() = listOfNotNull(score?.let { if (it == 1) "1 pt" else "$it pts" }, age)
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
