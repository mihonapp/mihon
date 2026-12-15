package mihon.feature.comments.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import eu.kanade.presentation.util.relativeTimeSpanString
import eu.kanade.tachiyomi.source.model.Comment
import eu.kanade.tachiyomi.util.system.copyToClipboard
import mihon.feature.comments.CommentBlock
import mihon.feature.comments.CommentMarkup
import mihon.feature.comments.CommentSpan
import mihon.feature.comments.CommentTree
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.OpenInNew
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import mihon.icons.materialsymbols.rounded.Star
import mihon.icons.materialsymbols.rounded.ThumbDown
import mihon.icons.materialsymbols.rounded.ThumbUp
import mihon.icons.materialsymbols.roundedfilled.Star
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.SECONDARY_ALPHA
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.secondaryItemAlpha

/**
 * One comment: a header with the avatar, name, date and rating, then the text and the counts.
 *
 * A tap on the header folds the comment down to it. A comment with replies draws a line down from
 * its avatar, ending in the row that opens or closes them.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CommentItem(
    comment: Comment,
    depth: Int,
    collapsed: Boolean,
    hiddenCount: Int,
    /** Whether the rule under the comment is drawn here, rather than under the row that ends its replies. */
    ruled: Boolean,
    showChapter: Boolean,
    /** The source it came from, when comments from several are shown together. */
    sourceName: String?,
    showAvatar: Boolean,
    hideSpoilers: Boolean,
    repliesExpanded: Boolean,
    loadingReplies: Boolean,
    referer: String?,
    onToggleCollapsed: () -> Unit,
    onToggleReplies: () -> Unit,
    onOpenInBrowser: (() -> Unit)?,
    /** Called when a long comment is closed again, so the sheet can bring its top back into view. */
    onShrink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var expanded by rememberSaveable(comment.id, comment.body) { mutableStateOf(false) }
    val toggleBody = {
        expanded = !expanded
        if (!expanded) onShrink()
    }
    val blocks = remember(comment.body) { CommentMarkup.blocks(CommentMarkup.parse(comment.body)) }
    val hasSpoilers = remember(blocks) {
        blocks.any { block -> block is CommentBlock.Text && block.spans.any { it.spoiler } }
    }
    // Per text block, as last laid out closed: its line count, and whether it ran past its share.
    val layouts = remember(comment.body) { mutableStateMapOf<Int, Pair<Int, Boolean>>() }
    // Set once the comment proves longer than it may run unfolded, which only a layout can tell.
    var folds by remember(comment.body) { mutableStateOf(false) }
    var revealed by remember(comment.id) { mutableStateOf(false) }
    var viewingAvatar by remember { mutableStateOf<String?>(null) }
    val hidden = (hideSpoilers || hasSpoilers) && !revealed
    val rating = comment.rating?.takeUnless { comment.deleted || hidden }
    // A site that judges a review instead of rating it gets its verdict where the stars would go.
    val verdict = comment.reactions
        .firstOrNull { it.sentiment != Comment.Sentiment.Neutral }
        .takeUnless { comment.deleted || hidden || rating != null }
    val avatar = avatarSize(depth)
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val replyCount = maxOf(CommentTree.count(comment.replies), comment.replyCount)
    val threaded = !collapsed && replyCount > 0
    val continues = threaded && repliesExpanded

    Column(
        modifier = modifier
            .fillMaxWidth()
            .rule(ruled && !continues)
            .padding(top = 12.dp, bottom = if (collapsed) 12.dp else 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = avatar)
                .height(IntrinsicSize.Min)
                .clickable(onClick = onToggleCollapsed),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(avatar)
                    .fillMaxHeight()
                    .drawBehind {
                        if (threaded) {
                            val x = size.width / 2
                            drawLine(
                                lineColor,
                                Offset(x, (size.height + avatar.toPx()) / 2),
                                Offset(x, size.height),
                                LINE.toPx(),
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                CommentAvatar(comment, avatar, showImage = showAvatar, onOpen = { viewingAvatar = it })
            }
            Spacer(Modifier.width(GAP))
            val details = listOfNotNull(
                comment.postedAt.takeIf { it > 0 }?.let { relativeTimeSpanString(it) },
                comment.chapterName?.takeIf { showChapter && it.isNotBlank() },
                stringResource(MR.strings.comments_pinned).takeIf { comment.pinned },
                "+$hiddenCount".takeIf { collapsed && hiddenCount > 0 },
            )
            val source: (@Composable () -> Unit)? = sourceName?.let { { HeaderLabel(it) } }
            HeaderGrid(
                modifier = Modifier.weight(1f),
                topStart = {
                    Text(
                        text = if (comment.deleted) stringResource(MR.strings.comments_deleted) else comment.author,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (comment.byUploader) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                },
                // The rating's place: the stars, else the site's verdict, else the source.
                topEnd = rating?.let { { CommentRating(it) } }
                    ?: verdict?.let { { CommentVerdict(it) } }
                    ?: source,
                bottomStart = details.takeIf { it.isNotEmpty() }?.let { { HeaderLabel(it.joinToString(" · ")) } },
                bottomEnd = source.takeIf { rating != null || verdict != null },
            )
        }

        viewingAvatar?.let { url -> CommentMediaDialog(url, referer, onDismissRequest = { viewingAvatar = null }) }
        if (collapsed) return@Column

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            Box(
                modifier = Modifier
                    .width(avatar)
                    .fillMaxHeight()
                    .then(if (threaded) Modifier.clickable(onClick = onToggleReplies) else Modifier)
                    .drawBehind {
                        if (threaded) {
                            val x = size.width / 2
                            drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), LINE.toPx())
                        }
                    },
            )
            Spacer(Modifier.width(GAP))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = if (threaded && !continues) 0.dp else 8.dp),
            ) {
                when {
                    comment.deleted -> Unit
                    hidden -> Text(
                        text = stringResource(MR.strings.comments_spoiler),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable(role = Role.Button, onClick = { revealed = true })
                            .padding(12.dp),
                    )
                    else -> {
                        // Closed, a long comment shows its first lines and the pictures among them; each
                        // block gets the lines the ones above it left. A comment only a few lines over
                        // isn't folded.
                        val shown = buildList {
                            var budget = when {
                                expanded -> Int.MAX_VALUE
                                folds -> COLLAPSED_LINES
                                else -> COLLAPSED_LINES + UNFOLDED_EXTRA_LINES
                            }
                            blocks.forEachIndexed { index, block ->
                                if (budget <= 0) return@buildList
                                add(IndexedValue(index, budget))
                                if (block is CommentBlock.Text && !expanded) {
                                    budget -= layouts[index]?.first ?: budget
                                }
                            }
                        }
                        // Only cut once the text above the cut is measured, so the label doesn't flash.
                        val measured = shown.all { blocks[it.index] !is CommentBlock.Text || it.index in layouts }
                        val long = (measured && shown.size < blocks.size) ||
                            shown.any { layouts[it.index]?.second == true }
                        if (long && !folds) SideEffect { folds = true }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            shown.forEach { (index, maxLines) ->
                                when (val block = blocks[index]) {
                                    is CommentBlock.Media -> CommentImages(block.urls, referer)
                                    is CommentBlock.Text -> Text(
                                        text = block.spans.toAnnotatedString(
                                            MaterialTheme.colorScheme.primary,
                                            MaterialTheme.colorScheme.onSurfaceVariant,
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = maxLines,
                                        overflow = TextOverflow.Ellipsis,
                                        onTextLayout = {
                                            val layout = it.lineCount to it.hasVisualOverflow
                                            if (!expanded && layouts[index] != layout) layouts[index] = layout
                                        },
                                        modifier = Modifier.combinedClickable(
                                            interactionSource = null,
                                            indication = null,
                                            onLongClick = {
                                                context.copyToClipboard(
                                                    comment.author,
                                                    CommentMarkup.plainText(comment.body),
                                                )
                                            },
                                            onClick = { if (expanded || long) toggleBody() },
                                        ),
                                    )
                                }
                            }
                        }
                        if (expanded || long) {
                            Text(
                                text = stringResource(
                                    if (expanded) MR.strings.manga_info_collapse else MR.strings.comments_read_more,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier
                                    .clickable(role = Role.Button, onClick = toggleBody)
                                    .padding(vertical = 4.dp),
                            )
                        }
                    }
                }
                if (!comment.deleted) {
                    Row(modifier = Modifier.heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                        CommentCounts(comment, Modifier.weight(1f))
                        if (onOpenInBrowser != null) {
                            IconButton(onClick = onOpenInBrowser, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = MaterialSymbols.AutoMirroredRounded.OpenInNew,
                                    contentDescription = stringResource(MR.strings.action_open_in_browser),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    val reactions = comment.reactions.filter { it !== verdict }
                    if (reactions.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            reactions.forEach { reaction ->
                                Text(
                                    text = listOfNotNull(reaction.emoji, reaction.label, reaction.count?.toString())
                                        .joinToString(" "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (threaded && !continues) {
            CommentRepliesRow(
                depth = depth,
                label = pluralStringResource(MR.plurals.comments_replies, replyCount, replyCount),
                open = false,
                loading = loadingReplies && comment.replies.isEmpty(),
                onClick = onToggleReplies,
            )
        }
    }
}

/** The row a thread line ends in: "3 replies" under a closed comment, "Hide replies" under an open one's. */
@Composable
fun CommentRepliesRow(
    /** Depth of the comment whose replies these are. */
    depth: Int,
    label: String,
    open: Boolean,
    loading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    ruled: Boolean = false,
) {
    val avatar = avatarSize(depth)
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    Row(
        modifier = modifier
            .rule(ruled)
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .height(32.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(avatar)
                .fillMaxHeight()
                .drawBehind {
                    // Down from the avatar, then bending into the label.
                    val x = size.width / 2
                    val y = size.height / 2
                    val radius = ELBOW.toPx()
                    drawLine(lineColor, Offset(x, 0f), Offset(x, y - radius), LINE.toPx())
                    drawArc(
                        color = lineColor,
                        startAngle = 180f,
                        sweepAngle = -90f,
                        useCenter = false,
                        topLeft = Offset(x, y - 2 * radius),
                        size = Size(2 * radius, 2 * radius),
                        style = Stroke(width = LINE.toPx()),
                    )
                    drawLine(
                        lineColor,
                        Offset(x + radius, y),
                        Offset(size.width + GAP.toPx() - 4.dp.toPx(), y),
                        LINE.toPx(),
                    )
                },
        )
        Spacer(Modifier.width(GAP))
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(4.dp))
        if (loading) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.5.dp)
        } else {
            Icon(
                imageVector = MaterialSymbols.Rounded.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(if (open) 180f else -90f),
            )
        }
    }
}

/**
 * A row with a thread line per ancestor beside it, each under that ancestor's avatar and closing its
 * replies when tapped.
 */
@Composable
fun CommentThreadRow(
    ancestors: List<String>,
    onCollapse: (String) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        ancestors.forEachIndexed { level, id ->
            val avatar = avatarSize(level)
            Box(
                modifier = Modifier
                    .width(avatar + GAP)
                    .fillMaxHeight()
                    .clickable { onCollapse(id) }
                    .drawBehind {
                        val x = avatar.toPx() / 2
                        drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), LINE.toPx())
                    },
            )
        }
        Box(modifier = Modifier.weight(1f)) { content() }
    }
}

/** A review's rating, always on five stars whatever the site's scale. */
@Composable
fun CommentRating(rating: Comment.Rating, modifier: Modifier = Modifier) {
    val valid = rating.value.isFinite() && rating.maximum.isFinite() && rating.maximum > 0 &&
        rating.value in 0.0..rating.maximum
    if (!valid) return
    val stars = Math.round(rating.value / rating.maximum * 50) / 10.0
    val value = stars.toString().removeSuffix(".0")
    val description = stringResource(MR.strings.comments_rating, value, "5")
    Row(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RatingStars(stars, Modifier.size(12.dp))
        Spacer(Modifier.width(4.dp))
        Text(value, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
fun RatingStars(stars: Double, starModifier: Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        repeat(5) { index ->
            val fraction = (stars - index).toFloat().coerceIn(0f, 1f)
            Box(starModifier) {
                Icon(MaterialSymbols.Rounded.Star, null, tint = MaterialTheme.colorScheme.outlineVariant)
                Icon(
                    imageVector = MaterialSymbols.RoundedFilled.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.drawWithContent {
                        clipRect(right = size.width * fraction) { this@drawWithContent.drawContent() }
                    },
                )
            }
        }
    }
}

@Composable
private fun CommentVerdict(reaction: Comment.Reaction, modifier: Modifier = Modifier) {
    val color = when (reaction.sentiment) {
        Comment.Sentiment.Positive -> if (isSystemInDarkTheme()) POSITIVE_DARK else POSITIVE_LIGHT
        Comment.Sentiment.Negative -> MaterialTheme.colorScheme.error
        Comment.Sentiment.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val label = listOfNotNull(reaction.label, reaction.count?.toString()).joinToString(" ")
    Row(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        val emoji = reaction.emoji
        if (emoji != null) {
            Text(emoji, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        } else {
            Icon(
                imageVector = if (reaction.sentiment == Comment.Sentiment.Negative) {
                    MaterialSymbols.Rounded.ThumbDown
                } else {
                    MaterialSymbols.Rounded.ThumbUp
                },
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(12.dp),
            )
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
    }
}

/**
 * The header beside the avatar: the name with the rating across the top, the date with the source
 * across the bottom, each pair centred on its own line. One row when there is nothing for the second.
 */
@Composable
private fun HeaderGrid(
    topStart: @Composable () -> Unit,
    topEnd: (@Composable () -> Unit)?,
    bottomStart: (@Composable () -> Unit)?,
    bottomEnd: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxHeight(), verticalArrangement = Arrangement.Center) {
        HeaderRow(topStart, topEnd)
        if (bottomStart != null || bottomEnd != null) HeaderRow(bottomStart, bottomEnd)
    }
}

@Composable
private fun HeaderRow(start: (@Composable () -> Unit)?, end: (@Composable () -> Unit)?) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.weight(1f)) { start?.invoke() }
        if (end != null) {
            Spacer(Modifier.width(8.dp))
            end()
        }
    }
}

@Composable
private fun HeaderLabel(text: String) {
    Text(
        text = text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Likes and dislikes as the site counts them, or its net score where it gives only that. */
@Composable
private fun CommentCounts(comment: Comment, modifier: Modifier = Modifier) {
    val likes = comment.likes
    val dislikes = comment.dislikes
    val net = comment.score.takeIf { likes == null && dislikes == null }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (likes != null || net != null) {
            Count(MaterialSymbols.Rounded.ThumbUp, (likes ?: net)!!, stringResource(MR.strings.comments_likes))
        }
        if (dislikes != null) {
            Count(MaterialSymbols.Rounded.ThumbDown, dislikes, stringResource(MR.strings.comments_dislikes))
        }
    }
}

@Composable
private fun Count(icon: androidx.compose.ui.graphics.vector.ImageVector, count: Int, label: String) {
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "$label: $count" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * A comment as a chapter's end previews it: its first lines, its pictures and its counts, only to
 * look at. A tap on it is the preview's own.
 */
@Composable
fun CommentPreviewItem(
    comment: Comment,
    sourceName: String?,
    showAvatar: Boolean,
    hideSpoilers: Boolean,
    referer: String?,
    ruled: Boolean,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(comment.body) { CommentMarkup.blocks(CommentMarkup.parse(comment.body)) }
    val hidden = hideSpoilers || blocks.any { block -> block is CommentBlock.Text && block.spans.any { it.spoiler } }
    val replyCount = maxOf(CommentTree.count(comment.replies), comment.replyCount)
    val byline = listOfNotNull(comment.author, comment.postedAt.takeIf { it > 0 }?.let { relativeTimeSpanString(it) })

    Row(
        modifier = modifier
            .fillMaxWidth()
            .rule(ruled)
            .padding(top = 12.dp, bottom = 8.dp),
    ) {
        CommentAvatar(comment, avatarSize(0), showImage = showAvatar, onOpen = null)
        Spacer(Modifier.width(GAP))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier
                    .heightIn(min = avatarSize(0))
                    .secondaryItemAlpha(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = byline.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (sourceName != null) {
                    Text(
                        text = sourceName,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            if (hidden) {
                Text(
                    text = stringResource(MR.strings.comments_spoiler),
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                    modifier = Modifier.secondaryItemAlpha(),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    blocks.forEach { block ->
                        when (block) {
                            is CommentBlock.Media -> CommentImages(block.urls, referer)
                            is CommentBlock.Text -> Text(
                                text = block.spans.toAnnotatedString(
                                    MaterialTheme.colorScheme.primary,
                                    LocalContentColor.current.copy(alpha = SECONDARY_ALPHA),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = PREVIEW_LINES,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Row(modifier = Modifier.heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                CommentCounts(comment, Modifier.weight(1f))
                if (replyCount > 0) {
                    Text(
                        text = pluralStringResource(MR.plurals.comments_replies, replyCount, replyCount),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.secondaryItemAlpha(),
                    )
                }
            }
        }
    }
}

/** Every comment has an avatar, so every thread line has somewhere to start. */
@Composable
private fun CommentAvatar(comment: Comment, size: Dp, showImage: Boolean, onOpen: ((String) -> Unit)?) {
    var failed by remember(comment.avatarUrl) { mutableStateOf(false) }
    val url = comment.avatarUrl?.takeIf { showImage && !comment.deleted && !failed }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (!comment.deleted) {
            Text(
                text = comment.author.take(1).uppercase(),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                style = if (size < 32.dp) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
            )
        }
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier
                    .matchParentSize()
                    .then(if (onOpen != null) Modifier.clickable { onOpen(url) } else Modifier),
            )
        }
    }
}

@Composable
private fun Modifier.rule(visible: Boolean): Modifier {
    if (!visible) return this
    val color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    return drawBehind {
        drawLine(
            brush = Brush.horizontalGradient(
                0f to Color.Transparent,
                RULE_FADE to color,
                1f - RULE_FADE to color,
                1f to Color.Transparent,
            ),
            start = Offset(0f, size.height),
            end = Offset(size.width, size.height),
            strokeWidth = 1.dp.toPx(),
        )
    }
}

private fun List<CommentSpan>.toAnnotatedString(linkColor: Color, quoteColor: Color): AnnotatedString =
    buildAnnotatedString {
        this@toAnnotatedString.forEach { span ->
            val style = SpanStyle(
                color = if (span.quote) quoteColor else Color.Unspecified,
                fontSize = if (span.heading) 1.15.em else TextUnit.Unspecified,
                fontWeight = if (span.bold || span.heading) FontWeight.Bold else null,
                fontStyle = if (span.italic || span.quote) FontStyle.Italic else null,
                fontFamily = if (span.code) FontFamily.Monospace else null,
                textDecoration = listOfNotNull(
                    TextDecoration.LineThrough.takeIf { span.strikethrough },
                    TextDecoration.Underline.takeIf { span.underline },
                ).takeIf { it.isNotEmpty() }?.let(TextDecoration::combine),
            )
            if (span.link != null) {
                withLink(LinkAnnotation.Url(span.link, TextLinkStyles(style.copy(color = linkColor)))) {
                    append(span.text)
                }
            } else {
                withStyle(style) { append(span.text) }
            }
        }
    }

private fun avatarSize(depth: Int): Dp = if (depth == 0) 24.dp else 20.dp

private val GAP = 12.dp
private val LINE = 1.5.dp
private val ELBOW = 10.dp
private const val RULE_FADE = 0.18f
private const val COLLAPSED_LINES = 8
private const val UNFOLDED_EXTRA_LINES = 4
private const val PREVIEW_LINES = 4

private val POSITIVE_LIGHT = Color(0xFF1B873F)
private val POSITIVE_DARK = Color(0xFF6FD08C)
