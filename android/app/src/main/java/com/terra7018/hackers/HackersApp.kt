package com.terra7018.hackers

import android.app.Activity
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

private val light = lightColorScheme(
    primary = Color(0xFFAD3908), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBC9), onPrimaryContainer = Color(0xFF662100),
    secondary = Color(0xFF77574B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDBC9), onSecondaryContainer = Color(0xFF5C2105),
    background = Color(0xFFFFF8F4), onBackground = Color(0xFF251A15),
    surface = Color(0xFFFFF8F4), onSurface = Color(0xFF251A15),
    surfaceVariant = Color(0xFFF6E8E0), onSurfaceVariant = Color(0xFF604D44),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF1EA),
    surfaceContainer = Color(0xFFFCEAE1),
    surfaceContainerHigh = Color(0xFFF6E3D9),
    surfaceContainerHighest = Color(0xFFF0DDD3),
    outline = Color(0xFF85736B), outlineVariant = Color(0xFFD8C2B8),
)
private val dark = darkColorScheme(
    primary = Color(0xFFFFB693), onPrimary = Color(0xFF5E1900),
    primaryContainer = Color(0xFF803000), onPrimaryContainer = Color(0xFFFFDBC9),
    secondary = Color(0xFFE7BDB0), onSecondary = Color(0xFF442A20),
    secondaryContainer = Color(0xFF632B0F), onSecondaryContainer = Color(0xFFFFDBC9),
    background = Color(0xFF1D1612), onBackground = Color(0xFFF2E0D7),
    surface = Color(0xFF1D1612), onSurface = Color(0xFFF2E0D7),
    surfaceVariant = Color(0xFF3A2D27), onSurfaceVariant = Color(0xFFDCC3B7),
    surfaceContainerLowest = Color(0xFF17100D),
    surfaceContainerLow = Color(0xFF251D19),
    surfaceContainer = Color(0xFF2A211D),
    surfaceContainerHigh = Color(0xFF352B26),
    surfaceContainerHighest = Color(0xFF403630),
    outline = Color(0xFFA08D84), outlineVariant = Color(0xFF53433C),
)

private enum class Screen { FEED, SEARCH, SETTINGS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HackersApp(model: HackersViewModel) {
    val context = LocalContext.current
    val settings by model.store.settings
    var screen by rememberSaveable { mutableStateOf(Screen.FEED) }
    var searchFieldFocused by rememberSaveable(stateSaver = Saver({ it }, { it })) {
        mutableStateOf(false)
    }
    val discussion = model.discussion
    val profile = model.profile
    val hasDetail = discussion != null || profile != null
    LaunchedEffect(hasDetail) {
        if (hasDetail) searchFieldFocused = false
    }
    val feedListStates = Category.entries.associateWith { category ->
        key(category) {
            remember(model.feedRefreshVersion(category)) { LazyListState() }
        }
    }
    val searchListState = rememberLazyListState()
    var lastSearchQuery by rememberSaveable { mutableStateOf(model.searchQuery) }
    var lastNewestFirst by rememberSaveable { mutableStateOf(model.newestFirst) }
    LaunchedEffect(model.searchQuery, model.newestFirst) {
        if (model.searchQuery != lastSearchQuery || model.newestFirst != lastNewestFirst) {
            lastSearchQuery = model.searchQuery
            lastNewestFirst = model.newestFirst
            searchListState.scrollToItem(0)
        }
    }
    val useDark = when (settings.theme) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val openUrl: (String) -> Unit = remember(context, model, settings.externalBrowser, useDark) {
        { url ->
            val id = itemId(url)
            if (id != null && id != model.discussion?.id) model.pushDiscussion(id)
            else context.openWeb(url, settings.externalBrowser, useDark)
        }
    }
    val openArticle: (Story) -> Unit = { story ->
        story.articleUrl?.let { url ->
            model.markRead(story.id)
            val id = itemId(url)
            if (id != null && id != model.discussion?.id) model.pushDiscussion(id)
            else context.openWeb(url, settings.externalBrowser, useDark, story.discussionUrl)
        }
    }
    val widgetArticle = model.pendingWidgetArticle
    LaunchedEffect(widgetArticle) {
        if (widgetArticle != null) model.consumeWidgetArticle()?.let(openArticle)
    }
    val back: () -> Unit = {
        if (model.discussion != null || model.profile != null) model.closeDetail() else screen = Screen.FEED
    }
    BackHandler(hasDetail || screen != Screen.FEED, back)
    SideEffect {
        (context as? Activity)?.window?.let { window ->
            val insets = WindowCompat.getInsetsController(window, window.decorView)
            insets.isAppearanceLightStatusBars = !useDark
            insets.isAppearanceLightNavigationBars = !useDark
        }
    }
    MaterialTheme(colorScheme = if (useDark) dark else light) {
        val density = LocalDensity.current
        val fontScale = density.fontScale
        val configuration = LocalConfiguration.current
        val showBrandSubtitle = !hasDetail && screen == Screen.FEED
        val compactSearch = !hasDetail && screen == Screen.SEARCH &&
            configuration.orientation == Configuration.ORIENTATION_LANDSCAPE && configuration.screenHeightDp < 480
        val topBarHeight = when {
            showBrandSubtitle && fontScale > 1.15f -> (64f * fontScale.coerceAtMost(1.75f)).dp
            compactSearch -> 48.dp
            else -> TopAppBarDefaults.TopAppBarExpandedHeight
        }
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    expandedHeight = topBarHeight,
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                    title = {
                        val title = when {
                            profile != null -> "Profile"
                            discussion != null -> "Discussion"
                            screen == Screen.SEARCH -> "Search"
                            screen == Screen.SETTINGS -> "Settings"
                            else -> "Hackers"
                        }
                        Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
                            Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (showBrandSubtitle) {
                                Text(
                                    "HACKER NEWS",
                                    style = MaterialTheme.typography.labelSmall,
                                    letterSpacing = 1.4.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        if (hasDetail || screen != Screen.FEED) {
                            IconButton(onClick = back) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                            }
                        }
                    },
                    actions = {
                        if (profile != null) {
                            if (profile.tab == ProfileTab.POSTS) {
                                ProfileSortButton(profile.sort, profile::selectSort)
                            }
                            IconButton(onClick = { context.share(profileUrl(profile.username)) }) {
                                Icon(Icons.Filled.Share, "Share profile")
                            }
                        } else if (discussion != null) {
                            discussion.story?.let { story ->
                                val saved = settings.bookmarks.any { it.id == story.id }
                                IconButton(onClick = { model.toggleBookmark(story) }) {
                                    Icon(
                                        if (saved) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                        if (saved) "Remove bookmark" else "Bookmark",
                                    )
                                }
                            }
                            IconButton(onClick = { context.share("$HN/item?id=${discussion.id}") }) {
                                Icon(Icons.Filled.Share, "Share discussion")
                            }
                        } else if (compactSearch) {
                            SearchSortOptions(model.newestFirst, model::updateSearchSort)
                        } else if (screen == Screen.FEED) {
                            if (model.category != Category.BOOKMARKS) {
                                IconButton(onClick = { model.loadFeed() }) { Icon(Icons.Filled.Refresh, "Refresh") }
                            }
                            IconButton(onClick = {
                                searchFieldFocused = true
                                screen = Screen.SEARCH
                            }) { Icon(Icons.Filled.Search, "Search") }
                            IconButton(
                                onClick = model::toggleBookmarks,
                                modifier = Modifier.semantics {
                                    stateDescription = if (model.category == Category.BOOKMARKS) "Selected" else "Not selected"
                                },
                            ) {
                                Icon(
                                    if (model.category == Category.BOOKMARKS) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    "Bookmarks",
                                )
                            }
                            IconButton(onClick = { screen = Screen.SETTINGS }) { Icon(Icons.Filled.Settings, "Settings") }
                        }
                    },
                )
            },
        ) { padding ->
            val modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
            val openStory: (Story) -> Unit = { model.openDiscussion(it.id, it) }
            when {
                profile != null -> ProfileScreen(
                    profile, settings, modifier,
                    openStory = { model.markRead(it.id); model.pushDiscussion(it.id, it) },
                    openArticle = openArticle,
                    openHistoryDiscussion = { id, target -> model.pushDiscussion(id, targetCommentId = target) },
                    openUrl = openUrl,
                    toggleBookmark = model::toggleBookmark,
                    openProfile = model::openProfile,
                )
                discussion != null -> DiscussionScreen(
                    discussion, modifier, openArticle, openUrl,
                    openOnHackerNews = { context.openWeb("$HN/item?id=${discussion.id}", settings.externalBrowser, useDark) },
                    shareComment = { id -> context.share("$HN/item?id=$id") },
                    openProfile = model::openProfile,
                    toggleThread = model::toggleThread,
                    load = model::loadDiscussion,
                    onTargetReached = model::clearCommentTarget,
                )
                screen == Screen.SETTINGS -> SettingsScreen(settings, model.store::update, modifier)
                screen == Screen.SEARCH -> SearchScreen(
                    model, settings, searchListState, modifier, openStory, openArticle,
                    autoFocus = searchFieldFocused,
                    onSearchFocusChanged = { searchFieldFocused = it },
                    showSortInHeader = !compactSearch,
                )
                else -> FeedScreen(model, settings, feedListStates, modifier, openStory, openArticle)
            }
        }
    }
}

private fun Context.openWeb(
    url: String,
    external: Boolean,
    useDark: Boolean,
    discussionUrl: String? = null,
) {
    val uri = Uri.parse(url)
    if (uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank()) return
    val genericWebIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/"))
        .addCategory(Intent.CATEGORY_BROWSABLE)
    val defaultBrowser = packageManager.resolveActivity(
        genericWebIntent, PackageManager.MATCH_DEFAULT_ONLY or PackageManager.GET_RESOLVED_FILTER,
    )?.takeIf { resolved ->
        val filter = resolved.filter
        resolved.activityInfo.packageName != packageName &&
            filter?.countDataAuthorities() == 0 && filter.countDataSchemeSpecificParts() == 0
    }
        ?.activityInfo?.packageName
    val customTabsBrowser = if (external || defaultBrowser == null) null
    else CustomTabsClient.getPackageName(this, listOf(defaultBrowser), true)
    val browserIntent = if (customTabsBrowser == null) {
        Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
    } else {
        val toolbarColor = (if (useDark) dark.surface else light.surface).toArgb()
        val colors = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(toolbarColor)
            .setNavigationBarColor(toolbarColor)
            .build()
        val builder = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_ON)
            .setColorScheme(if (useDark) CustomTabsIntent.COLOR_SCHEME_DARK else CustomTabsIntent.COLOR_SCHEME_LIGHT)
            .setDefaultColorSchemeParams(colors)
        if (discussionUrl != null) {
            val discussionIntent = Intent(Intent.ACTION_VIEW, Uri.parse(discussionUrl), this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pendingDiscussion = PendingIntent.getActivity(
                this,
                discussionUrl.hashCode(),
                discussionIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addMenuItem("View HN Discussion", pendingDiscussion)
        }
        builder.build().intent.apply { data = uri }
    }
    try {
        val target = customTabsBrowser ?: defaultBrowser
        val launchIntent = when {
            target != null -> browserIntent.setPackage(target)
            uri.scheme == "https" && uri.host == "news.ycombinator.com" && uri.path == "/item" ->
                Intent.createChooser(browserIntent, null).putExtra(
                    Intent.EXTRA_EXCLUDE_COMPONENTS,
                    arrayOf(ComponentName(this, MainActivity::class.java)),
                )
            else -> browserIntent
        }
        startActivity(launchIntent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "No browser is available.", Toast.LENGTH_SHORT).show()
    }
}

private fun Context.share(url: String) {
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
    }, null))
}
