package com.terra7018.hackers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

@Composable
fun DiscussionScreen(
    discussion: DiscussionUi,
    modifier: Modifier,
    openArticle: (Story) -> Unit,
    openUrl: (String) -> Unit,
    openOnHackerNews: () -> Unit,
    toggleThread: (Long) -> Unit,
    load: (Boolean) -> Unit,
) {
    val comments = discussion.comments
    val rows = remember(comments.items, discussion.collapsed) {
        projectComments(comments.items, discussion.collapsed)
    }
    key(discussion.id) {
        LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    discussion.story?.let { story ->
                        story.domain?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                        Text(story.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        if (story.metadata().isNotEmpty()) {
                            Text(story.metadata(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (story.articleUrl != null) Button(onClick = { openArticle(story) }) { Text("Read article") }
                    }
                    discussion.bodyHtml?.let { FormattedBody(it, openUrl) }
                    OutlinedButton(onClick = openOnHackerNews) { Text("Open on Hacker News") }
                    Text("Comments", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
            items(rows, key = { it.comment.id }) { row ->
                CommentEntry(row, openUrl) { toggleThread(row.comment.id) }
            }
            if (rows.isEmpty()) {
                item {
                    when {
                        comments.loading -> Loading(Modifier.fillMaxWidth().padding(24.dp))
                        comments.error -> Failure("Couldn’t load this discussion.", { load(false) }, Modifier.fillMaxWidth())
                        else -> EmptyMessage("No comments yet.", Modifier.fillMaxWidth())
                    }
                }
            } else if (comments.loading || comments.error || comments.next != null) {
                item { PageFooter(comments, "Load more comments") { load(true) } }
            }
        }
    }
}

@Composable
private fun CommentEntry(row: CommentRow, openUrl: (String) -> Unit, toggle: () -> Unit) {
    val comment = row.comment
    val author = comment.author ?: "unknown"
    val shape = MaterialTheme.shapes.medium
    val outline = if (comment.depth == 0) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primaryContainer
    Surface(
        modifier = Modifier.fillMaxWidth().padding(start = (comment.depth.coerceAtMost(6) * 12).dp)
            .border(BorderStroke(1.dp, outline), shape),
        color = MaterialTheme.colorScheme.surface,
        shape = shape,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    listOfNotNull(author, comment.age).joinToString(" · "),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (row.replyCount > 0) {
                    TextButton(
                        onClick = toggle,
                        modifier = Modifier.semantics {
                            contentDescription = if (row.collapsed) "Expand thread by $author" else "Collapse thread by $author"
                        },
                    ) {
                        Text(if (row.collapsed) "Show ${row.replyCount}" else "Hide replies")
                    }
                }
            }
            FormattedBody(comment.bodyHtml.ifBlank { "[unavailable]" }, openUrl)
        }
    }
}

@Composable
private fun FormattedBody(html: String, openUrl: (String) -> Unit) {
    val linkColor = MaterialTheme.colorScheme.primary
    val formatted = remember(html, linkColor, openUrl) {
        AnnotatedString.fromHtml(
            html,
            linkStyles = TextLinkStyles(style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
            linkInteractionListener = { link -> if (link is LinkAnnotation.Url) openUrl(link.url) },
        )
    }
    Text(formatted, style = MaterialTheme.typography.bodyMedium)
}
