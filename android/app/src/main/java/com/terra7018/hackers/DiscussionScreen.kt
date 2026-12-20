package com.terra7018.hackers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val DiscussionWidth = 760.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscussionScreen(
    discussion: DiscussionUi,
    modifier: Modifier,
    openArticle: (Story) -> Unit,
    openUrl: (String) -> Unit,
    openOnHackerNews: () -> Unit,
    shareComment: (Long) -> Unit,
    toggleThread: (Long) -> Unit,
    load: (Boolean) -> Unit,
) {
    val comments = discussion.comments
    val rows = remember(comments.items, discussion.collapsed) {
        projectComments(comments.items, discussion.collapsed)
    }
    key(discussion.id) {
        LazyColumn(
            modifier,
            state = discussion.scrollState,
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(
                    Modifier.widthIn(max = DiscussionWidth).fillMaxWidth().padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    discussion.story?.let { story ->
                        story.domain?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                        Text(story.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        if (story.metadata().isNotEmpty()) {
                            Text(story.metadata(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    discussion.bodyHtml?.let { FormattedBody(it, openUrl, linkPlainUrls = true) }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        discussion.story?.takeIf { it.articleUrl != null }?.let { story ->
                            Button(onClick = { openArticle(story) }) { Text("Read article") }
                        }
                        OutlinedButton(onClick = openOnHackerNews) { Text("Open on Hacker News") }
                    }
                    Text(
                        "Comments",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() },
                    )
                }
            }
            items(rows, key = { it.comment.id }) { row ->
                Box(Modifier.widthIn(max = DiscussionWidth).fillMaxWidth()) {
                    CommentEntry(row, openUrl, { shareComment(row.comment.id) }) { toggleThread(row.comment.id) }
                }
            }
            if (rows.isEmpty()) {
                item {
                    Box(Modifier.widthIn(max = DiscussionWidth).fillMaxWidth()) {
                        when {
                            comments.loading -> Loading(Modifier.fillMaxWidth().padding(24.dp))
                            comments.error -> Failure("Couldn’t load this discussion.", { load(false) }, Modifier.fillMaxWidth())
                            else -> EmptyMessage("No comments yet.", Modifier.fillMaxWidth())
                        }
                    }
                }
            } else if (comments.loading || comments.error || comments.next != null) {
                item {
                    Box(Modifier.widthIn(max = DiscussionWidth).fillMaxWidth()) {
                        PageFooter(comments, "Load more comments") { load(true) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun CommentEntry(row: CommentRow, openUrl: (String) -> Unit, share: () -> Unit, toggle: () -> Unit) {
    val comment = row.comment
    val author = comment.author ?: "unknown"
    val shape = MaterialTheme.shapes.medium
    val depth = comment.depth.coerceIn(0, 5)
    val indentStep = if (LocalDensity.current.fontScale >= 1.5f) 8 else 12
    val railColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    val outline = MaterialTheme.colorScheme.surfaceVariant
    var menuOpen by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().drawBehind {
            repeat(depth) { level ->
                val inset = (3 + indentStep * level).dp.toPx()
                val x = if (layoutDirection == LayoutDirection.Ltr) inset else size.width - inset
                drawLine(railColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
            }
        }.padding(start = (depth * indentStep).dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().border(BorderStroke(1.dp, outline), shape),
            color = MaterialTheme.colorScheme.surface,
            shape = shape,
        ) {
            Column(
                Modifier.combinedClickable(
                    onClickLabel = if (row.collapsed) "Expand comment" else "Collapse comment",
                    onLongClickLabel = "Comment options",
                    onLongClick = { menuOpen = true },
                    onClick = toggle,
                ).padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        listOfNotNull(author, comment.age).joinToString(" · "),
                        modifier = Modifier.align(Alignment.CenterVertically).padding(end = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (row.replyCount > 0 || row.collapsed) {
                        TextButton(
                            onClick = toggle,
                            modifier = Modifier.align(Alignment.CenterVertically).semantics {
                                contentDescription = if (row.collapsed) "Expand thread by $author" else "Collapse thread by $author"
                                if (row.collapsed && row.replyCount > 0) {
                                    stateDescription = if (row.replyCount == 1) "1 reply hidden" else "${row.replyCount} replies hidden"
                                }
                            },
                        ) {
                            Text(
                                when {
                                    !row.collapsed -> "Hide replies"
                                    row.replyCount > 0 -> "Show ${row.replyCount}"
                                    else -> "Show comment"
                                },
                                Modifier.clearAndSetSemantics {},
                            )
                        }
                    }
                }
                if (!row.collapsed) FormattedBody(comment.bodyHtml.ifBlank { "[unavailable]" }, openUrl)
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(text = { Text("Share comment") }, onClick = {
                menuOpen = false
                share()
            })
        }
    }
}

@Composable
private fun FormattedBody(html: String, openUrl: (String) -> Unit, linkPlainUrls: Boolean = false) {
    val linkColor = MaterialTheme.colorScheme.primary
    val formatted = remember(html, linkColor, openUrl, linkPlainUrls) {
        formatBodyHtml(
            html,
            linkStyles = TextLinkStyles(style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
            linkInteractionListener = { link -> if (link is LinkAnnotation.Url) openUrl(link.url) },
            linkPlainUrls = linkPlainUrls,
        )
    }
    Text(formatted, style = MaterialTheme.typography.bodyMedium)
}
