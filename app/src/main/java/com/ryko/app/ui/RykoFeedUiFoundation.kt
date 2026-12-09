package com.ryko.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import android.net.Uri
import coil3.compose.AsyncImage

/** Ryko-owned presentation model. It deliberately contains no AniSync types. */
data class RykoFeedUiPost(
    val id: Int,
    val author: String,
    val handle: String,
    val body: String,
    val timestamp: String,
    val mediaTitle: String? = null,
    val coverUrl: String? = null,
    val likeCount: Int = 0,
    val replyCount: Int = 0,
    val isPinned: Boolean = false,
    val isLocked: Boolean = false,
)

private data class RykoFeedUiReply(
    val id: Int,
    val parentId: Int?,
    val author: String,
    val body: String,
    val timestamp: String,
    val likes: Int = 0,
    val liked: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RykoFeedActivityDetailScreen(
    post: RykoFeedUiPost,
    onBack: () -> Unit,
) {
    val replies = remember(post.id) {
        mutableStateListOf(
            RykoFeedUiReply(1, null, "Mika", "The character development in this arc is genuinely excellent.", "8 min ago", 12),
            RykoFeedUiReply(2, 1, "Haruto", "Agreed. The earlier chapters make this payoff even better.", "6 min ago", 4),
            RykoFeedUiReply(3, null, "Sora", "The panel composition was my favourite part.", "3 min ago", 7)
        )
    }
    var liked by rememberSaveable(post.id) { mutableStateOf(false) }
    var subscribed by rememberSaveable(post.id) { mutableStateOf(false) }
    var composerOpen by rememberSaveable(post.id) { mutableStateOf(false) }
    var replyTarget by rememberSaveable(post.id) { mutableStateOf<Int?>(null) }
    var menuReply by rememberSaveable(post.id) { mutableStateOf<Int?>(null) }
    var showPostMenu by rememberSaveable(post.id) { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable(post.id) { mutableStateOf(false) }
    var editingReply by rememberSaveable(post.id) { mutableStateOf<Int?>(null) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Activity", fontWeight = FontWeight.Bold) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = { subscribed = !subscribed }) {
                    Icon(
                        if (subscribed) Icons.Filled.Notifications else Icons.Filled.NotificationsNone,
                        contentDescription = if (subscribed) "Unsubscribe" else "Subscribe"
                    )
                }
                IconButton(onClick = { showPostMenu = true }) {
                    Icon(Icons.Filled.MoreHoriz, contentDescription = "More options")
                }
            }
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RykoFeedAvatar(post.author)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(post.author, fontWeight = FontWeight.Bold)
                                Text("${post.handle} · ${post.timestamp}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (post.isPinned) AssistChip(onClick = {}, label = { Text("Pinned") })
                        }
                        Text(post.body, style = MaterialTheme.typography.bodyLarge)
                        if (!post.mediaTitle.isNullOrBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!post.coverUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = post.coverUrl,
                                        contentDescription = post.mediaTitle,
                                        modifier = Modifier.size(66.dp, 90.dp).clip(RoundedCornerShape(10.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text("Associated media", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(post.mediaTitle, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            IconButton(onClick = { liked = !liked }) {
                                Icon(if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, contentDescription = "Like", tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("${post.likeCount + if (liked) 1 else 0}", style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.width(12.dp))
                            Icon(Icons.Filled.Edit, contentDescription = "Replies", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${post.replyCount + replies.size}", style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { subscribed = !subscribed }) {
                                Icon(if (subscribed) Icons.Filled.Notifications else Icons.Filled.NotificationsNone, contentDescription = "Subscribe")
                            }
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Replies", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("${replies.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(replies.filter { it.parentId == null }, key = { it.id }) { reply ->
                RykoReplyBranch(
                    reply = reply,
                    allReplies = replies,
                    depth = 0,
                    onReply = { replyTarget = it; composerOpen = true },
                    onLike = { id ->
                        val index = replies.indexOfFirst { it.id == id }
                        if (index >= 0) replies[index] = replies[index].copy(
                            liked = !replies[index].liked,
                            likes = replies[index].likes + if (replies[index].liked) -1 else 1
                        )
                    },
                    onMenu = { menuReply = it }
                )
            }
            item { Spacer(Modifier.size(72.dp)) }
        }
        Surface(shadowElevation = 4.dp, color = MaterialTheme.colorScheme.surface) {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Write a reply…", modifier = Modifier.weight(1f).clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable {
                        replyTarget = null
                        composerOpen = true
                    }.padding(horizontal = 16.dp, vertical = 13.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(onClick = { replyTarget = null; composerOpen = true }) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Write reply", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    if (composerOpen) {
        RykoRichTextComposerSheet(
            title = if (replyTarget == null) "Write a reply" else "Reply to comment",
            initialText = editingReply?.let { id -> replies.firstOrNull { it.id == id }?.body }.orEmpty(),
            submitLabel = if (editingReply == null) "Reply" else "Save",
            onDismiss = { composerOpen = false; editingReply = null },
            onSubmit = { body ->
                if (editingReply != null) {
                    val index = replies.indexOfFirst { it.id == editingReply }
                    if (index >= 0) replies[index] = replies[index].copy(body = body)
                } else {
                    replies.add(RykoFeedUiReply(
                        id = (replies.maxOfOrNull { it.id } ?: 0) + 1,
                        parentId = replyTarget,
                        author = "You",
                        body = body,
                        timestamp = "Just now"
                    ))
                }
                composerOpen = false
                editingReply = null
            }
        )
    }

    if (showPostMenu) {
        androidx.compose.material3.DropdownMenu(expanded = true, onDismissRequest = { showPostMenu = false }) {
            androidx.compose.material3.DropdownMenuItem(text = { Text("Share activity") }, onClick = { showPostMenu = false })
            androidx.compose.material3.DropdownMenuItem(text = { Text(if (subscribed) "Unsubscribe" else "Subscribe") }, onClick = { subscribed = !subscribed; showPostMenu = false })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Edit activity (preview)") }, onClick = { showPostMenu = false })
        }
    }
    if (menuReply != null) {
        val selectedReply = replies.firstOrNull { it.id == menuReply }
        AlertDialog(
            onDismissRequest = { menuReply = null },
            title = { Text("Reply options") },
            text = { Text(selectedReply?.author ?: "") },
            confirmButton = {
                TextButton(onClick = {
                    selectedReply?.let { editingReply = it.id; composerOpen = true }
                    menuReply = null
                }) { Text("Edit") }
            },
            dismissButton = {
                TextButton(onClick = { selectedReply?.let { replies.remove(it) }; menuReply = null }) { Text("Delete") }
            }
        )
    }
    if (showDeleteDialog) {
        AlertDialog(onDismissRequest = { showDeleteDialog = false }, confirmButton = {
            TextButton(onClick = { showDeleteDialog = false }) { Text("OK") }
        }, title = { Text("Preview only") }, text = { Text("Post deletion will be connected after the UI review.") })
    }
}

@Composable
private fun RykoReplyBranch(
    reply: RykoFeedUiReply,
    allReplies: List<RykoFeedUiReply>,
    depth: Int,
    onReply: (Int) -> Unit,
    onLike: (Int) -> Unit,
    onMenu: (Int) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(start = (depth.coerceAtMost(4) * 16).dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RykoFeedAvatar(reply.author)
                    Column(Modifier.weight(1f).padding(start = 9.dp)) {
                        Text(reply.author, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                        Text(reply.timestamp, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onMenu(reply.id) }) { Icon(Icons.Filled.MoreHoriz, contentDescription = "Reply options") }
                }
                Text(reply.body, style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onLike(reply.id) }) {
                        Icon(if (reply.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, contentDescription = null)
                        Text(" ${reply.likes}")
                    }
                    TextButton(onClick = { onReply(reply.id) }) { Text("Reply") }
                }
            }
        }
        if (depth < 4) {
            allReplies.filter { it.parentId == reply.id }.forEach { child ->
                RykoReplyBranch(child, allReplies, depth + 1, onReply, onLike, onMenu)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RykoRichTextComposerSheet(
    title: String,
    initialText: String = "",
    submitLabel: String = "Post",
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(initialText)) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var attachment by rememberSaveable { mutableStateOf<String?>(null) }
    var showAttachHelp by remember { mutableStateOf(false) }
    val undoStack = remember { mutableStateListOf<String>() }
    val redoStack = remember { mutableStateListOf<String>() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        attachment = uri?.toString()
    }
    val context = LocalContext.current
    val maxLength = 10000

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        windowInsets = WindowInsets(0, 0, 0, 0),
        dragHandle = null
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = { preview = !preview }) {
                    Icon(Icons.Filled.Preview, contentDescription = if (preview) "Edit" else "Preview")
                }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
            if (preview) {
                Surface(
                    Modifier.fillMaxWidth().weight(1f, fill = false),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Text(value.text.ifBlank { "Nothing to preview yet." }, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
                }
            } else {
                BasicTextField(
                    value = value,
                    onValueChange = { next ->
                        if (next.text.length <= maxLength) {
                            undoStack.add(value.text)
                            redoStack.clear()
                            value = next
                        }
                    },
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false).background(
                        MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(16.dp)
                    ).padding(16.dp),
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, lineHeight = 24.sp),
                    minLines = 5,
                    maxLines = 10,
                    decorationBox = { inner ->
                        Box {
                            if (value.text.isEmpty()) Text("Write something for the community…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            inner()
                        }
                    }
                )
            }
            if (attachment != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.AttachFile, contentDescription = null)
                    Text("Attachment selected", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = { attachment = null }) { Text("Remove") }
                }
            }
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FormatTool(Icons.AutoMirrored.Filled.Undo, "Undo", undoStack.isNotEmpty()) {
                    if (undoStack.isNotEmpty()) {
                        redoStack.add(value.text)
                        value = TextFieldValue(undoStack.removeAt(undoStack.lastIndex))
                    }
                }
                FormatTool(Icons.AutoMirrored.Filled.Redo, "Redo", redoStack.isNotEmpty()) {
                    if (redoStack.isNotEmpty()) {
                        undoStack.add(value.text)
                        value = TextFieldValue(redoStack.removeAt(redoStack.lastIndex))
                    }
                }
                FormatTool(Icons.Filled.AttachFile, "Attach media", true) {
                    picker.launch(arrayOf("image/*", "video/*"))
                }
                FormatTool(Icons.Filled.FormatBold, "Bold", !preview) { value = value.wrapSelection("**", "**") }
                FormatTool(Icons.Filled.FormatItalic, "Italic", !preview) { value = value.wrapSelection("_", "_") }
                FormatTool(Icons.Filled.FormatStrikethrough, "Strikethrough", !preview) { value = value.wrapSelection("~~", "~~") }
                FormatTool(Icons.Filled.Code, "Code", !preview) { value = value.wrapSelection("`", "`") }
                FormatTool(Icons.Filled.Link, "Link", !preview) { value = value.wrapSelection("[", "](url)") }
                FormatTool(Icons.Filled.VisibilityOff, "Spoiler", !preview) { value = value.wrapSelection("~!", "!~") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${value.text.length}/$maxLength", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Cancel") }
                androidx.compose.material3.Button(
                    onClick = { onSubmit(value.text.trim()) },
                    enabled = value.text.isNotBlank()
                ) { Text(submitLabel) }
            }
        }
    }
    if (showAttachHelp) {
        AlertDialog(onDismissRequest = { showAttachHelp = false }, confirmButton = {
            TextButton(onClick = { showAttachHelp = false }) { Text("OK") }
        }, title = { Text("Media attachment") }, text = { Text("Selected media is preview-only until Ryko's upload service is connected.") })
    }
}

@Composable
private fun FormatTool(
    image: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    FilledTonalIconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(38.dp)) {
        Icon(image, contentDescription = description, modifier = Modifier.size(18.dp))
    }
}

private fun TextFieldValue.wrapSelection(prefix: String, suffix: String): TextFieldValue {
    val start = selection.min.coerceIn(0, text.length)
    val end = selection.max.coerceIn(start, text.length)
    val selected = text.substring(start, end)
    val updated = text.replaceRange(start, end, prefix + selected + suffix)
    val cursor = if (selected.isEmpty()) start + prefix.length else start + prefix.length + selected.length + suffix.length
    return copy(text = updated, selection = TextRange(cursor))
}

@Composable
private fun RykoFeedAvatar(label: String) {
    Surface(modifier = Modifier.size(40.dp), shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Box(contentAlignment = Alignment.Center) {
            Text(label.take(1).uppercase(), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}
