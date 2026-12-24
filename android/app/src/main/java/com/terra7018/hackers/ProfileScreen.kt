package com.terra7018.hackers

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val ProfileWidth = 760.dp

@Composable
internal fun ViewProfileMenuItem(openProfile: () -> Unit) {
    DropdownMenuItem(text = { Text("View Profile") }, onClick = openProfile)
}

@Composable
internal fun ProfileSortButton(sort: ProfilePostSort, select: (ProfilePostSort) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.AutoMirrored.Filled.List, "Sort posts")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ProfilePostSort.entries.forEach { order ->
                DropdownMenuItem(
                    text = { Text(order.label) },
                    onClick = { expanded = false; select(order) },
                    trailingIcon = if (order == sort) {
                        { Icon(Icons.Filled.Check, "Selected") }
                    } else null,
                )
            }
        }
    }
}

@Composable
internal fun ProfileScreen(
    model: ProfileViewModel,
    settings: UserSettings,
    modifier: Modifier,
    openStory: (Story) -> Unit,
    openArticle: (Story) -> Unit,
    openHistoryDiscussion: (Long, Long?) -> Unit,
    openUrl: (String) -> Unit,
    toggleBookmark: (Story) -> Unit,
    openProfile: (String) -> Unit,
) {
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        val content = Modifier.widthIn(max = ProfileWidth).fillMaxSize()
        val header: @Composable () -> Unit = {
            ProfileSummary(model, openUrl)
            TabRow(selectedTabIndex = model.tab.ordinal, modifier = Modifier.fillMaxWidth()) {
                ProfileTab.entries.forEach { tab ->
                    Tab(
                        selected = model.tab == tab,
                        onClick = { model.selectTab(tab) },
                        text = { Text(tab.label) },
                    )
                }
            }
        }
        when (model.tab) {
            ProfileTab.POSTS -> {
                val bookmarks = settings.bookmarks.mapTo(mutableSetOf(), Story::id)
                ProfileHistoryList(model.posts, Story::id, "posts", content, header, model::refresh) { story ->
                    StoryEntry(
                        story, settings.compact, story.id in settings.readStories, settings.dimRead,
                        story.id in bookmarks, { openStory(story) }, { openArticle(story) },
                        { toggleBookmark(story) }, openProfile,
                        opensArticle = settings.opensArticleOnTap(story),
                        abbreviateAges = true,
                    )
                }
            }
            ProfileTab.COMMENTS -> ProfileHistoryList(
                model.comments, ProfileComment::id, "comments", content, header, model::refresh,
            ) { comment ->
                ProfileCommentEntry(comment, openHistoryDiscussion)
            }
        }
    }
}

@Composable
private fun ProfileSummary(model: ProfileViewModel, openUrl: (String) -> Unit) {
    val profile = model.profile
    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(
                    Icons.Filled.Person, contentDescription = null,
                    modifier = Modifier.size(56.dp).padding(12.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Column {
                Text(
                    model.username, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() },
                )
                profile?.karma?.let { Text("$it karma", style = MaterialTheme.typography.bodyMedium) }
                profile?.joined?.let { Text("Joined $it", style = MaterialTheme.typography.bodyMedium) }
            }
        }
        profile?.aboutHtml?.takeIf(String::isNotBlank)?.let {
            FormattedBody(it, openUrl, linkPlainUrls = true)
        }
        when {
            model.profileError -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Couldn’t load profile details.")
                TextButton(onClick = model::loadProfile) { Text("Retry") }
            }
            model.profileLoading && profile == null -> Loading(Modifier.fillMaxWidth())
            profile == null -> Text("Public profile not found.")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> ProfileHistoryList(
    history: ProfileHistory<T>,
    id: (T) -> Long,
    name: String,
    modifier: Modifier,
    header: @Composable () -> Unit,
    refresh: () -> Unit,
    row: @Composable (T) -> Unit,
) {
    key(history) {
        val page = history.page
        val state = history.scrollState
        LaunchedEffect(history) {
            snapshotFlow {
                val current = history.page
                val layout = state.layoutInfo
                val last = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
                current.next != null && !current.loading && !current.refreshing && !current.error &&
                    last >= 0 && last >= layout.totalItemsCount - 4
            }.collect { if (it) history.load(true) }
        }
        PullToRefreshBox(isRefreshing = page.refreshing, onRefresh = refresh, modifier = modifier) {
            LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
                item("summary") { header() }
                if (page.refreshError) {
                    item("refresh-error") {
                        Failure("Couldn’t refresh $name.", refresh, Modifier.fillMaxWidth())
                    }
                }
                items(page.items, key = { id(it) }) {
                    row(it)
                    HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.surfaceVariant)
                }
                item("footer") {
                    when {
                        page.items.isEmpty() && page.loading -> Loading(Modifier.fillMaxWidth().padding(24.dp))
                        page.items.isEmpty() && page.error && page.next == null ->
                            Failure("Couldn’t load $name.", { history.load(false) }, Modifier.fillMaxWidth())
                        page.loading || page.error || page.next != null ->
                            PageFooter(page, "Load more $name") { history.load(true) }
                        page.items.isEmpty() -> EmptyMessage("No $name found.", Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileCommentEntry(comment: ProfileComment, openDiscussion: (Long, Long?) -> Unit) {
    val story = comment.storyId ?: comment.id
    val body = remember(comment.bodyHtml) { formatBodyHtml(comment.bodyHtml, TextLinkStyles(), {}).text }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Open full discussion") { openDiscussion(story, null) }
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                comment.storyTitle ?: "Discussion",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val age = comment.age
            val shortAge = abbreviatedPostAge(age)
            if (age != null && shortAge != null) {
                Text(
                    shortAge.uppercase(), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clearAndSetSemantics { contentDescription = age },
                )
            }
        }
        Text(
            body, style = MaterialTheme.typography.bodyMedium, maxLines = 5, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Open comment") { openDiscussion(story, comment.id) }
                .padding(vertical = 4.dp),
        )
    }
}
