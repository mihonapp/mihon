package com.ryko.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Reply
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
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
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
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.ryko.app.data.anilist.AniListTokenStore
import com.ryko.app.data.social.AniListSocialFeedRepository
import com.ryko.app.ui.social.RykoActivityContent
import kotlinx.coroutines.launch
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
    val isLiked: Boolean = false,
    val avatarUrl: String = "",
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
    onUserClick: (String) -> Unit = {},
    onMediaClick: (String, Int) -> Unit = { _, _ -> },
) {
    val replies = remember(post.id) { mutableStateListOf<RykoFeedUiReply>() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accountConnected = remember { AniListTokenStore.read(context) != null }
    var liked by rememberSaveable(post.id) { mutableStateOf(post.isLiked) }
    var likeCount by rememberSaveable(post.id) { mutableIntStateOf(post.likeCount) }
    var showConnectDialog by rememberSaveable(post.id) { mutableStateOf(false) }
    var subscribed by rememberSaveable(post.id) { mutableStateOf(false) }
    var composerOpen by rememberSaveable(post.id) { mutableStateOf(false) }
    var replyTarget by rememberSaveable(post.id) { mutableStateOf<Int?>(null) }
    var menuReply by rememberSaveable(post.id) { mutableStateOf<Int?>(null) }
    var showPostMenu by rememberSaveable(post.id) { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable(post.id) { mutableStateOf(false) }
    var editingReply by rememberSaveable(post.id) { mutableStateOf<Int?>(null) }
    var likeError by rememberSaveable(post.id) { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Activity", fontWeight = FontWeight.Bold) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            actions = { }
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
                            RykoFeedAvatar(post.author, post.avatarUrl) { onUserClick(post.author) }
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(post.author, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onUserClick(post.author) })
                                Text("${post.handle} · ${post.timestamp}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (post.isPinned) AssistChip(onClick = {}, label = { Text("Pinned") })
                        }
                        RykoActivityContent(post.body, onUserClick = onUserClick, onMediaClick = onMediaClick)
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
                            IconButton(
                                enabled = !post.isLocked,
                                onClick = {
                                    if (!accountConnected) showConnectDialog = true
                                    else scope.launch {
                                        try {
                                            AniListSocialFeedRepository.toggleActivityLike(context, post.id)
                                            liked = !liked
                                            likeCount += if (liked) 1 else -1
                                            likeError = null
                                        } catch (error: Exception) {
                                            likeError = error.message ?: "Could not update like."
                                        }
                                    }
                                }
                            ) {
                                Icon(if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, contentDescription = "Like", tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(likeCount.toString(), style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.width(12.dp))
                            Icon(Icons.Filled.Edit, contentDescription = "Replies", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(post.replyCount.toString(), style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Replies", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("${post.replyCount}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (replies.isEmpty()) {
                item {
                    Text(
                        if (post.replyCount > 0) "Replies are not loaded in this version yet." else "Be the first to reply.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(replies.filter { it.parentId == null }, key = { it.id }) { reply ->
                RykoReplyBranch(
                    reply = reply,
                    allReplies = replies,
                    depth = 0,
                    originalPoster = post.author,
                    onReply = { replyTarget = it; composerOpen = true },
                    onLike = { id ->
                        val index = replies.indexOfFirst { it.id == id }
                        if (index >= 0) replies[index] = replies[index].copy(
                            liked = !replies[index].liked,
                            likes = replies[index].likes + if (replies[index].liked) -1 else 1
                        )
                    },
                    onMenu = { menuReply = it },
                    onUserClick = onUserClick
                )
            }
            item { Spacer(Modifier.size(72.dp)) }
        }
        Surface(shadowElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Text(
                "Reply posting is not connected yet",
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
    if (showConnectDialog) {
        AlertDialog(
            onDismissRequest = { showConnectDialog = false },
            title = { Text("Connect AniList to like") },
            text = { Text("Likes are saved to your AniList account. Connect your account in the Account tab before liking this activity.") },
            confirmButton = { TextButton(onClick = { showConnectDialog = false }) { Text("Got it") } }
        )
    }
    likeError?.let { message ->
        AlertDialog(
            onDismissRequest = { likeError = null },
            title = { Text("Like wasn't updated") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { likeError = null }) { Text("OK") } }
        )
    }

}

@Composable
private fun RykoReplyBranch(
    reply: RykoFeedUiReply,
    allReplies: List<RykoFeedUiReply>,
    depth: Int,
    originalPoster: String,
    onReply: (Int) -> Unit,
    onLike: (Int) -> Unit,
    onMenu: (Int) -> Unit,
    onUserClick: (String) -> Unit,
) {
    val children = allReplies.filter { it.parentId == reply.id }
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).animateContentSize(),
        verticalAlignment = Alignment.Top
    ) {
        if (depth > 0) {
            Box(
                Modifier.width(2.dp).fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f).padding(vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RykoFeedAvatar(reply.author, onClick = { onUserClick(reply.author) })
                Column(Modifier.weight(1f).padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(reply.author, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall, modifier = Modifier.clickable { onUserClick(reply.author) })
                        if (reply.author.equals(originalPoster, ignoreCase = true)) {
                            Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(50)) {
                                Text("OP", Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onTertiaryContainer, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Text(reply.timestamp, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { onMenu(reply.id) }) {
                    Icon(Icons.Filled.MoreHoriz, contentDescription = "Reply options")
                }
            }
            Text(reply.body, style = MaterialTheme.typography.bodyLarge, lineHeight = 24.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onLike(reply.id) }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            if (reply.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = "Like reply",
                            tint = if (reply.liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Text(reply.likes.toString(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { onReply(reply.id) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, modifier = Modifier.size(17.dp))
                    Text(" Reply")
                }
            }
            if (children.isNotEmpty() && depth < 5) {
                Column(Modifier.padding(start = 2.dp)) {
                    children.forEach { child ->
                        RykoReplyBranch(child, allReplies, depth + 1, originalPoster, onReply, onLike, onMenu, onUserClick)
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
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
    var attachmentLabel by rememberSaveable { mutableStateOf<String?>(null) }
    var showAttachmentSheet by rememberSaveable { mutableStateOf(false) }
    var showUrlDialog by rememberSaveable { mutableStateOf(false) }
    var urlInput by rememberSaveable { mutableStateOf("") }
    val undoStack = remember { mutableStateListOf<String>() }
    val redoStack = remember { mutableStateListOf<String>() }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { attachment = it.toString(); attachmentLabel = "Photo or GIF" }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { attachment = it.toString(); attachmentLabel = "Video" }
    }
    val maxLength = 10000

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = {
            Box(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 5.dp), contentAlignment = Alignment.Center) {
                Surface(Modifier.size(34.dp, 4.dp), shape = CircleShape, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)) {}
            }
        }
    ) {
        Column(
            Modifier.fillMaxWidth().animateContentSize().imePadding().navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        if (preview) "Preview your message" else "Share something with the community",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { preview = !preview }, shapes = IconButtonDefaults.shapes()) {
                    Icon(if (preview) Icons.Filled.Edit else Icons.Filled.Preview, contentDescription = if (preview) "Edit message" else "Preview message")
                }
                TextButton(onClick = onDismiss) { Text("Close") }
            }

            androidx.compose.animation.AnimatedContent(targetState = preview, label = "composer-preview") { showingPreview ->
                if (showingPreview) {
                    Surface(
                        Modifier.fillMaxWidth().heightIn(min = 164.dp, max = 260.dp),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Text(
                            value.text.ifBlank { "Nothing to preview yet." },
                            Modifier.padding(18.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (value.text.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                        )
                    }
                } else {
                    BasicTextField(
                        value = value,
                        onValueChange = { next ->
                            if (next.text.length <= maxLength) {
                                if (next.text != value.text) {
                                    undoStack.add(value.text)
                                    if (undoStack.size > 80) undoStack.removeAt(0)
                                    redoStack.clear()
                                }
                                value = next
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 164.dp, max = 260.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(22.dp))
                            .padding(18.dp),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface, lineHeight = 25.sp),
                        minLines = 5,
                        maxLines = 10,
                        decorationBox = { inner ->
                            Box {
                                if (value.text.isEmpty()) Text("Write something for the community…", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                inner()
                            }
                        }
                    )
                }
            }

            AnimatedVisibility(visible = attachment != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 8.dp, end = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.AttachFile, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(attachmentLabel ?: "Attachment", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            Text(if (attachmentLabel == "Link") attachment.orEmpty() else "Selected · preview only", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { attachment = null; attachmentLabel = null }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove attachment")
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Add to your post", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("FORMATTING", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.sp)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalIconButton(
                        onClick = { showAttachmentSheet = true },
                        modifier = Modifier.size(46.dp),
                        shapes = IconButtonDefaults.shapes()
                    ) {
                        Icon(Icons.Filled.AttachFile, contentDescription = "Attach media")
                    }
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        FormatTool(Icons.AutoMirrored.Filled.Undo, "Undo", undoStack.isNotEmpty()) {
                            if (undoStack.isNotEmpty()) { redoStack.add(value.text); value = TextFieldValue(undoStack.removeAt(undoStack.lastIndex)) }
                        }
                        FormatTool(Icons.AutoMirrored.Filled.Redo, "Redo", redoStack.isNotEmpty()) {
                            if (redoStack.isNotEmpty()) { undoStack.add(value.text); value = TextFieldValue(redoStack.removeAt(redoStack.lastIndex)) }
                        }
                        FormatTool(Icons.Filled.FormatBold, "Bold", !preview) { value = value.wrapSelection("**", "**") }
                        FormatTool(Icons.Filled.FormatItalic, "Italic", !preview) { value = value.wrapSelection("_", "_") }
                        FormatTool(Icons.Filled.FormatStrikethrough, "Strikethrough", !preview) { value = value.wrapSelection("~~", "~~") }
                        FormatTool(Icons.Filled.Code, "Code", !preview) { value = value.wrapSelection("\u0060", "\u0060") }
                        FormatTool(Icons.Filled.Link, "Link", !preview) { value = value.wrapSelection("[", "](url)") }
                        FormatTool(Icons.Filled.VisibilityOff, "Spoiler", !preview) { value = value.wrapSelection("~!", "!~") }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(value.text.length.toString() + "/" + maxLength, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Cancel") }
                androidx.compose.material3.Button(
                    onClick = { onSubmit(value.text.trim()) },
                    enabled = value.text.isNotBlank(),
                    shape = MaterialTheme.shapes.extraLarge
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(" " + submitLabel)
                }
            }
        }
    }

    if (showAttachmentSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAttachmentSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            dragHandle = {
                Box(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
                    Surface(Modifier.size(34.dp, 4.dp), shape = CircleShape, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)) {}
                }
            }
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Attach media", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Add an image, video or hosted link", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
                AttachmentOption({ Icon(Icons.Filled.Image, contentDescription = null) }, "Photo or GIF", "From your gallery or downloads") {
                    showAttachmentSheet = false
                    imagePicker.launch(arrayOf("image/*"))
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
                AttachmentOption({ Icon(Icons.Filled.Movie, contentDescription = null) }, "Video", "WebM or MP4") {
                    showAttachmentSheet = false
                    videoPicker.launch(arrayOf("video/*"))
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
                AttachmentOption({ Icon(Icons.Filled.Link, contentDescription = null) }, "Insert URL", "Already-hosted image or video") {
                    showAttachmentSheet = false
                    showUrlDialog = true
                }
            }
        }
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text("Insert media URL") },
            text = {
                OutlinedTextField(value = urlInput, onValueChange = { urlInput = it }, label = { Text("https://…") }, placeholder = { Text("Paste an image or video URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(
                    onClick = { attachment = urlInput.trim(); attachmentLabel = "Link"; showUrlDialog = false },
                    enabled = urlInput.trim().startsWith("https://") || urlInput.trim().startsWith("http://")
                ) { Text("Insert") }
            },
            dismissButton = { TextButton(onClick = { showUrlDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AttachmentOption(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    androidx.compose.material3.Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(Modifier.size(44.dp), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Box(contentAlignment = Alignment.Center) {
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSecondaryContainer) { icon() }
                }
            }
            Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun FormatTool(
    image: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(42.dp), shapes = IconButtonDefaults.shapes()) {
        Icon(image, contentDescription = description, modifier = Modifier.size(20.dp))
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
private fun RykoFeedAvatar(label: String, avatarUrl: String = "", onClick: (() -> Unit)? = null) {
    Surface(
        modifier = Modifier.size(40.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (avatarUrl.isNotBlank()) {
                AsyncImage(avatarUrl, contentDescription = "$label avatar", modifier = Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
            } else {
                Text(label.take(1).uppercase(), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
    }
}
