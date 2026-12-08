package com.ryko.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Reply
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anisync.android.domain.ForumComment
import com.ryko.app.ui.RykoDiscussionViewModel

private data class CommentRow(val comment: ForumComment, val depth: Int)

private fun flattenComments(comments: List<ForumComment>): List<CommentRow> = buildList {
    fun add(items: List<ForumComment>, depth: Int) {
        items.forEach { comment ->
            add(CommentRow(comment, depth))
            add(comment.childComments, depth + 1)
        }
    }
    add(comments, 0)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RykoDiscussionScreen(
    threadId: Int,
    onBack: () -> Unit,
    viewModel: RykoDiscussionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(threadId) { viewModel.load(threadId) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.thread?.title ?: "Discussion", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        bottomBar = {
            if (state.thread != null && !state.thread!!.isLocked) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.replyTarget?.let {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Replying to ${it.authorName}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                            TextButton(onClick = viewModel::cancelReply) { Text("Cancel") }
                        }
                    }
                    OutlinedTextField(
                        value = state.draft,
                        onValueChange = viewModel::setDraft,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Write a reply…") },
                        minLines = 1,
                        maxLines = 5,
                        enabled = !state.sending,
                    )
                    Button(
                        onClick = { viewModel.submitReply(threadId) },
                        enabled = state.draft.isNotBlank() && !state.sending,
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        if (state.sending) CircularProgressIndicator() else Text("Send")
                    }
                }
            }
        }
    ) { padding ->
        when {
            state.loading && state.thread == null -> BoxLoading(Modifier.fillMaxSize().padding(padding))
            state.thread == null -> Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(state.error ?: "Discussion unavailable")
                Button(onClick = { viewModel.load(threadId, force = true) }) { Text("Retry") }
            }
            else -> {
                val thread = state.thread!!
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text(thread.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                Text("By ${thread.authorName}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(12.dp))
                                Text(android.text.Html.fromHtml(thread.body.orEmpty(), android.text.Html.FROM_HTML_MODE_COMPACT).toString())
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { viewModel.toggleThreadLike(threadId) }) {
                                        Icon(
                                            if (thread.isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                            contentDescription = "Like discussion",
                                            tint = if (thread.isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(thread.likeCount.toString())
                                    Spacer(Modifier.weight(1f))
                                    Text("${thread.replyCount} replies", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        Text("Replies", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (state.error != null) Text(state.error!!, color = MaterialTheme.colorScheme.error)
                    }
                    items(flattenComments(state.comments), key = { it.comment.id }) { row ->
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(start = (row.depth * 18).dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(row.comment.authorName, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(6.dp))
                                Text(android.text.Html.fromHtml(row.comment.body, android.text.Html.FROM_HTML_MODE_COMPACT).toString())
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { viewModel.toggleCommentLike(threadId, row.comment.id) }) {
                                        Icon(
                                            if (row.comment.isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                            contentDescription = "Like reply",
                                            tint = if (row.comment.isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(row.comment.likeCount.toString(), style = MaterialTheme.typography.labelMedium)
                                    TextButton(onClick = { viewModel.beginReply(row.comment) }) {
                                        Icon(Icons.Outlined.Reply, contentDescription = null)
                                        Text("Reply")
                                    }
                                }
                            }
                        }
                    }
                    if (state.comments.isEmpty()) item { Text("No replies yet. Start the discussion.") }
                }
            }
        }
    }
}

@Composable
private fun BoxLoading(modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Box(modifier, contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}
