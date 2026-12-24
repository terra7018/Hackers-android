package com.terra7018.hackers

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

private val ReadableWidth = 760.dp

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
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (category == Category.BOOKMARKS) {
            Text(
                "Bookmarks",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.widthIn(max = ReadableWidth).fillMaxWidth()
                    .padding(20.dp, 12.dp).semantics { heading() },
            )
        } else {
            Row(
                Modifier.widthIn(max = ReadableWidth).fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Category.entries.filter { it.path != null }.forEach {
                    FilterChip(
                        selected = it == category,
                        onClick = { model.selectCategory(it) },
                        label = { Text(it.label) },
                        modifier = Modifier.semantics { role = Role.Tab },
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
                openProfile = model::openProfile,
                load = model::loadFeed,
                onRefresh = if (category == Category.BOOKMARKS) null else ({ model.loadFeed() }),
                empty = if (category == Category.BOOKMARKS) "No bookmarks yet. Save stories using the heart icon." else "No stories in this feed.",
                abbreviateAges = true,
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
    showSortInHeader: Boolean,
) {
    val search = model.search
    val query = search.query.trim()
    val author = search.author
    val focus = LocalFocusManager.current
    val windowInfo = LocalWindowInfo.current
    val searchField = remember { FocusRequester() }
    val scrollHeader = LocalDensity.current.fontScale >= 1.4f
    var focusOnEntry by remember { mutableStateOf(autoFocus) }
    var editingAuthor by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (focusOnEntry && scrollHeader) {
            listState.scrollToItem(0)
        }
    }
    val header: @Composable () -> Unit = {
        var fieldFocused by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (focusOnEntry) {
                snapshotFlow { windowInfo.isWindowFocused }.first { it }
                searchField.requestFocus()
                focusOnEntry = false
            }
        }
        Column(
            Modifier.widthIn(max = ReadableWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                search.query, search::updateQuery,
                modifier = Modifier.fillMaxWidth()
                    .focusRequester(searchField).onFocusChanged {
                        if (fieldFocused != it.isFocused) {
                            fieldFocused = it.isFocused
                            if (windowInfo.isWindowFocused) onSearchFocusChanged(fieldFocused)
                        }
                    },
                label = { Text("Search Hacker News") },
                trailingIcon = if (search.query.isNotEmpty()) {
                    {
                        IconButton(onClick = {
                            search.updateQuery("")
                            searchField.requestFocus()
                        }) { Icon(Icons.Filled.Close, "Clear search") }
                    }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            )
            if (showSortInHeader) SearchSortOptions(search.newestFirst, search::updateSort)
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = author != null,
                    onClick = {
                        focus.clearFocus()
                        editingAuthor = true
                    },
                    label = { Text(author ?: "Author", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Filled.Person, null) },
                    modifier = Modifier.widthIn(max = 240.dp),
                )
                if (author != null) {
                    IconButton(onClick = { search.updateAuthor(null) }) {
                        Icon(Icons.Filled.Close, "Clear author")
                    }
                }
            }
        }
    }
    Column(modifier.imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (!scrollHeader) header()
        StoryList(
            page = search.results,
            settings = settings,
            listState = listState,
            openStory = openStory,
            openArticle = openArticle,
            toggleBookmark = model::toggleBookmark,
            openProfile = model::openProfile,
            load = search::load,
            onRefresh = null,
            empty = when {
                author != null -> "No matching stories. Usernames are case sensitive."
                query.isEmpty() -> "Search Hacker News stories by keyword."
                else -> "No matching stories."
            },
            header = if (scrollHeader) header else null,
            paginationKey = Triple(query, author, search.newestFirst),
        )
    }
    if (editingAuthor) {
        SearchAuthorDialog(author, search::updateAuthor, onDismiss = { editingAuthor = false })
    }
}

@Composable
private fun SearchAuthorDialog(author: String?, onApply: (String) -> Boolean, onDismiss: () -> Unit) {
    var input by rememberSaveable { mutableStateOf(author.orEmpty()) }
    val valid = normalizeSearchAuthor(input) != null
    val invalid = input.isNotBlank() && !valid
    val field = remember { FocusRequester() }
    val apply = { if (valid && onApply(input)) onDismiss() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Filter by author") },
        text = {
            val windowInfo = LocalWindowInfo.current
            LaunchedEffect(Unit) {
                snapshotFlow { windowInfo.isWindowFocused }.first { it }
                field.requestFocus()
            }
            OutlinedTextField(
                input, { input = it },
                modifier = Modifier.fillMaxWidth().focusRequester(field),
                label = { Text("Username") },
                singleLine = true,
                isError = invalid,
                supportingText = if (invalid) {
                    { Text("Use letters, numbers, dashes or underscores.") }
                } else null,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { apply() }),
            )
        },
        confirmButton = { TextButton(onClick = apply, enabled = valid) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun SearchSortOptions(newestFirst: Boolean, updateSort: (Boolean) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(false to "Popular", true to "Newest").forEach { (newest, label) ->
            FilterChip(
                selected = newest == newestFirst,
                onClick = { updateSort(newest) },
                label = { Text(label) },
                modifier = Modifier.semantics { role = Role.RadioButton },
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
    openProfile: (String) -> Unit,
    load: (Boolean) -> Unit,
    onRefresh: (() -> Unit)?,
    empty: String,
    modifier: Modifier = Modifier.fillMaxSize(),
    header: (@Composable () -> Unit)? = null,
    paginationKey: Any? = null,
    abbreviateAges: Boolean = false,
) {
    val content: @Composable () -> Unit = {
        if (page.items.isEmpty() && header == null) {
            when {
                page.loading -> Loading(modifier)
                page.error -> Failure("Couldn’t load stories.", { load(false) }, modifier)
                else -> EmptyMessage(empty, modifier)
            }
        } else {
            val currentPage by rememberUpdatedState(page)
            val currentLoad by rememberUpdatedState(load)
            LaunchedEffect(listState, paginationKey) {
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

            Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
                if (page.refreshError) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.widthIn(max = ReadableWidth).fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {
                                liveRegion = LiveRegionMode.Polite
                            }) {
                                Text(
                                    "Couldn’t refresh stories.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    "Showing previously loaded stories.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { load(false) }) { Text("Retry") }
                        }
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    contentPadding = PaddingValues(bottom = 12.dp),
                ) {
                    if (header != null) {
                        item(key = "header") { header() }
                    }
                    if (page.items.isEmpty()) {
                        item(key = "empty") {
                            Box(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) {
                                when {
                                    page.loading -> Loading(Modifier.fillMaxWidth().padding(24.dp))
                                    page.error -> Failure("Couldn’t load stories.", { load(false) }, Modifier.fillMaxWidth())
                                    else -> EmptyMessage(empty, Modifier.fillMaxWidth())
                                }
                            }
                        }
                        return@LazyColumn
                    }
                    val bookmarkedIds = settings.bookmarks.mapTo(mutableSetOf(), Story::id)
                    items(page.items, key = Story::id) { story ->
                        Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) {
                            StoryEntry(
                                story, settings.compact, story.id in settings.readStories, settings.dimRead,
                                story.id in bookmarkedIds, { openStory(story) }, { openArticle(story) },
                                { toggleBookmark(story) }, openProfile,
                                opensArticle = settings.opensArticleOnTap(story),
                                abbreviateAges = abbreviateAges,
                            )
                            HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.surfaceVariant)
                        }
                    }
                    if (!page.refreshing && (page.loading || page.error || page.next != null)) {
                        item(key = "page-footer") {
                            Box(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) {
                                PageFooter(page, "Load more stories") { load(true) }
                            }
                        }
                    }
                }
            }
        }
    }

    if (onRefresh != null) {
        PullToRefreshBox(
            isRefreshing = page.refreshing,
            onRefresh = onRefresh,
            modifier = modifier,
        ) {
            content()
        }
    } else {
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StoryEntry(
    story: Story,
    compact: Boolean,
    read: Boolean,
    dimRead: Boolean,
    bookmarked: Boolean,
    openStory: () -> Unit,
    openArticle: () -> Unit,
    toggleBookmark: () -> Unit,
    openProfile: (String) -> Unit,
    opensArticle: Boolean,
    abbreviateAges: Boolean,
) {
    val dimmed = read && dimRead
    Column(
        Modifier.fillMaxWidth()
            .semantics { if (read) stateDescription = "Read" }
            .clickable(
                onClickLabel = if (opensArticle) "Open article" else "Open discussion",
                onClick = if (opensArticle) openArticle else openStory,
            )
            .padding(start = 20.dp, end = 20.dp, top = if (compact) 10.dp else 16.dp, bottom = 7.dp),
    ) {
        val shortAge = if (abbreviateAges) abbreviatedPostAge(story.age)?.uppercase() else null
        val headerInfo = if (compact) story.compactMetadata(if (abbreviateAges) shortAge else story.age)
        else shortAge.orEmpty()
        if (story.domain != null || headerInfo.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                story.domain?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                if (headerInfo.isNotEmpty()) {
                    val prefix = if (story.domain != null) "· " else ""
                    val metadataSemantics = if (shortAge != null && story.age != null) {
                        Modifier.clearAndSetSemantics {
                            contentDescription = if (compact) story.compactMetadata(story.age) else story.age
                        }
                    } else Modifier
                    Text(
                        "$prefix$headerInfo",
                        modifier = metadataSemantics,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        val readAlpha = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) 0.85f else 0.72f
        Text(
            story.title,
            style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            fontWeight = if (dimmed) FontWeight.Normal else FontWeight.SemiBold,
            color = if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = readAlpha)
            else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 3.dp),
        )
        if (!compact) {
            val metadata = story.metadata(includeAge = !abbreviateAges)
            if (metadata.isNotEmpty()) {
                Text(
                    metadata, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.Center,
        ) {
            Surface(
                onClick = openStory,
                color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small,
                modifier = Modifier.align(Alignment.CenterVertically),
            ) {
                Text(
                    story.commentCount?.let { if (it == 1) "1 comment" else "$it comments" } ?: "Discussion",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            if (story.articleUrl != null) {
                TextButton(
                    onClick = openArticle,
                    modifier = Modifier.align(Alignment.CenterVertically).semantics { contentDescription = "Read article: ${story.title}" },
                ) {
                    Text("Read article", Modifier.clearAndSetSemantics {})
                }
            }
            val bookmarkAction = if (bookmarked) "Remove bookmark" else "Bookmark"
            IconButton(
                onClick = toggleBookmark,
                modifier = Modifier.align(Alignment.CenterVertically)
                    .semantics { contentDescription = "$bookmarkAction: ${story.title}" },
            ) {
                Icon(if (bookmarked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, contentDescription = null)
            }
            story.author?.let { author ->
                var menuOpen by remember { mutableStateOf(false) }
                Box(Modifier.align(Alignment.CenterVertically)) {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Post options: ${story.title}")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        ViewProfileMenuItem {
                            menuOpen = false
                            openProfile(author)
                        }
                    }
                }
            }
        }
    }
}

fun Story.metadata(includeAge: Boolean = true) =
    listOfNotNull(score?.let { if (it == 1) "1 point" else "$it points" }, author, age.takeIf { includeAge })
    .joinToString(" · ")

private fun Story.compactMetadata(ageLabel: String?) =
    listOfNotNull(score?.let { if (it == 1) "1 pt" else "$it pts" }, ageLabel)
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
