package com.ryko.app.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anisync.android.domain.ForumComment
import com.ryko.app.ui.RykoDiscussionViewModel

private data class CommentRow(val comment: ForumComment, val depth: Int)

private fun flattenComments(comments: List<ForumComment>): List<CommentRow> = buildList {
    val stack = ArrayDeque<Pair<ForumComment, Int>>()
    comments.asReversed().forEach { stack.addLast(it to 0) }
    while (stack.isNotEmpty()) {
        val (comment, depth) = stack.removeLast()
        add(CommentRow(comment, depth))
        comment.childComments.asReversed().forEach { stack.addLast(it to depth + 1) }
    }
}

private fun relativeTime(unixSeconds: Long): String =
    DateUtils.getRelativeTimeSpanString(unixSeconds * 1000L, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RykoDiscussionScreen(
    threadId: Int,
    onBack: () -> Unit,
    viewModel: RykoDiscussionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(threadId) { viewModel.load(threadId) }

    if (state.pendingDelete != null) {
        AlertDialog(
            onDismissRequest = viewModel::cancelDelete,
            title = { Text("Delete reply?") },
            text = { Text("This reply will be permanently deleted.") },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmDelete(threadId) }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelDelete) { Text("Cancel") }
            },
        )
    }

    if (state.likesTitle != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissLikes,
            title = { Text(state.likesTitle ?: "Likes") },
            text = {
                when {
                    state.likesLoading -> CircularProgressIndicator()
                    state.likes.isEmpty() -> Text("No likes to show.")
                    else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.likes.forEach { user ->
                            Text(user.name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = viewModel::dismissLikes) { Text("Close") } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.thread?.title ?: "Discussion", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            if (state.thread != null && !state.thread!!.isLocked) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.editingComment?.let {
                        ComposerContext("Editing reply", onCancel = viewModel::cancelComposer)
                    } ?: state.replyTarget?.let {
                        ComposerContext("Replying to ${it.authorName}", onCancel = viewModel::cancelComposer)
                    }
                    OutlinedTextField(
                        value = state.draft,
                        onValueChange = viewModel::setDraft,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(if (state.editingComment != null) "Edit your reply…" else "Write a reply…") },
                        minLines = 1,
                        maxLines = 5,
                        enabled = !state.sending,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (state.editingComment != null) "Changes are saved to your reply" else "Be respectful and stay on topic",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { viewModel.submitReply(threadId) },
                            enabled = state.draft.isNotBlank() && !state.sending,
                        ) {
                            if (state.sending) CircularProgressIndicator() else Text(if (state.editingComment != null) "Save" else "Send")
                        }
                    }
                }
            }
        },
    ) { padding ->
        when {
            state.loading && state.thread == null -> LoadingState(Modifier.fillMaxSize().padding(padding))
            state.thread == null -> Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(state.error ?: "Discussion unavailable")
                Button(onClick = { viewModel.load(threadId, force = true) }) { Text("Retry") }
            }
            else -> {
                val thread = state.thread!!
                val rows = remember(state.comments) { flattenComments(state.comments) }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text(thread.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                Text("By ${thread.authorName} · ${relativeTime(thread.createdAt)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(12.dp))
                                Text(android.text.Html.fromHtml(thread.body.orEmpty(), android.text.Html.FROM_HTML_MODE_COMPACT).toString())
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { viewModel.toggleThreadLike(threadId) }) {
                                        Icon(
                                            if (thread.isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                            contentDescription = "Like discussion",
                                            tint = if (thread.isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    TextButton(onClick = { viewModel.showThreadLikes(threadId) }) { Text(thread.likeCount.toString()) }
                                    Spacer(Modifier.weight(1f))
                                    Text("${thread.replyCount} replies", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Replies", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            TextButton(onClick = { viewModel.changeSort(threadId, "ID_DESC") }) { Text(if (state.sort == "ID_DESC") "Newest ✓" else "Newest") }
                            TextButton(onClick = { viewModel.changeSort(threadId, "ID") }) { Text(if (state.sort == "ID") "Oldest ✓" else "Oldest") }
                        }
                        if (state.error != null) Text(state.error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    items(rows, key = { it.comment.id }) { row ->
                        CommentCard(
                            row = row,
                            isOwner = state.viewerId != null && state.viewerId == row.comment.authorId,
                            onLike = { viewModel.toggleCommentLike(threadId, row.comment.id) },
                            onLikeCount = { viewModel.showCommentLikes(row.comment.id) },
                            onReply = { viewModel.beginReply(row.comment) },
                            onEdit = { viewModel.beginEdit(row.comment) },
                            onDelete = { viewModel.requestDelete(row.comment) },
                            onCopy = { clipboard.setText(AnnotatedString(row.comment.bodyMarkdown ?: row.comment.body)) },
                        )
                    }
                    if (state.comments.isEmpty() && !state.loading) {
                        item { Text("No replies yet. Start the discussion.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    if (state.hasNextPage) {
                        item {
                            Button(
                                onClick = { viewModel.loadMore(threadId) },
                                enabled = !state.loadingMore,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (state.loadingMore) CircularProgressIndicator() else Text("Load more replies")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComposerContext(label: String, onCancel: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        TextButton(onClick = onCancel) { Text("Cancel") }
    }
}

@Composable
private fun CommentCard(
    row: CommentRow,
    isOwner: Boolean,
    onLike: () -> Unit,
    onLikeCount: () -> Unit,
    onReply: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().padding(start = (row.depth.coerceAtMost(5) * 14).dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .padding(end = 9.dp)
                        .height(32.dp)
                        .fillMaxWidth(0.11f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(row.comment.authorName.take(1).uppercase(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    Text(row.comment.authorName, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Text(relativeTime(row.comment.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box {
                    TextButton(onClick = { menuExpanded = true }) { Text("•••") }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(text = { Text("Copy text") }, onClick = { menuExpanded = false; onCopy() })
                        if (isOwner) {
                            DropdownMenuItem(text = { Text("Edit") }, onClick = { menuExpanded = false; onEdit() })
                            DropdownMenuItem(text = { Text("Delete") }, onClick = { menuExpanded = false; onDelete() })
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(android.text.Html.fromHtml(row.comment.body, android.text.Html.FROM_HTML_MODE_COMPACT).toString())
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onLike) {
                    Icon(
                        if (row.comment.isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Like reply",
                        tint = if (row.comment.isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onLikeCount) { Text(row.comment.likeCount.toString()) }
                TextButton(onClick = onReply) { Text("Reply") }
            }
        }
    }
}

@Composable
private fun LoadingState(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}
