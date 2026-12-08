package com.ryko.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModelStoreOwner
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import com.anisync.android.R
import com.anisync.android.domain.ForumThread
import com.anisync.android.domain.MediaDetails
import com.anisync.android.domain.MediaFollowingEntry
import com.anisync.android.domain.MediaReview
import com.anisync.android.domain.TitleSet
import com.anisync.android.presentation.components.AppCircularProgressIndicator
import com.anisync.android.presentation.components.LocalWhatsNew
import com.anisync.android.presentation.components.alert.LocalRateLimitMonitor
import com.anisync.android.presentation.components.alert.ProvideToastManager
import com.anisync.android.presentation.components.ReviewCard
import com.anisync.android.presentation.components.SectionHeader
import com.anisync.android.presentation.components.HeaderLevel
import com.anisync.android.presentation.components.UserAvatar
import com.anisync.android.presentation.details.PreviewLoad
import com.anisync.android.presentation.details.MediaDetailsViewModel as AniSyncMediaDetailsViewModel
import com.anisync.android.presentation.details.DetailsUiState as AniSyncDetailsUiState
import com.anisync.android.presentation.details.components.FollowingListSheet
import com.anisync.android.presentation.details.components.FollowingRow
import com.anisync.android.presentation.details.components.ReviewsListSheet
import com.anisync.android.presentation.forum.ThreadHandoffs
import com.anisync.android.presentation.navigation.MorphCardHost
import com.anisync.android.presentation.navigation.Morphs
import com.anisync.android.presentation.navigation.morphCard
import com.anisync.android.presentation.navigation.rememberMorphSource
import com.anisync.android.presentation.profile.ProfileHandoffs
import com.anisync.android.presentation.review.ReviewHandoffs
import com.anisync.android.presentation.util.LocalAdaptiveInfo
import com.anisync.android.presentation.util.LocalAppSettings
import com.anisync.android.presentation.util.LocalLinkPreviewProvider
import com.anisync.android.presentation.util.LocalMainNavBarInset
import com.anisync.android.presentation.util.LocalTitleLanguage
import com.anisync.android.presentation.util.rememberAdaptiveInfo
import com.ryko.app.ui.RykoSocialSessionViewModel

@Composable
internal fun AniSyncMediaSocialTabRoute(
    mediaId: Int,
    viewModelStoreOwner: ViewModelStoreOwner,
    onDiscussionClick: (ForumThread) -> Unit,
    onViewAllDiscussions: () -> Unit,
    onStartDiscussion: () -> Unit,
    onWriteReview: () -> Unit,
    onReviewClick: (MediaReview) -> Unit,
    onUserClick: (String) -> Unit,
) {
    // Synchronise Ryko's token before constructing AniSync's media ViewModel.
    // AniSync starts account-scoped flows during ViewModel initialisation, so
    // creating it first can race the account activation on a fresh install.
    val socialSessionViewModel: RykoSocialSessionViewModel =
        hiltViewModel(viewModelStoreOwner = viewModelStoreOwner)
    val sessionReady by socialSessionViewModel.sessionReady.collectAsStateWithLifecycle()

    LaunchedEffect(mediaId) {
        socialSessionViewModel.syncFromRyko()
    }

    if (sessionReady) {
        // Match the AniSync host's required CompositionLocals. In particular,
        // ReviewCard -> PrepareArtworkPalette reads LocalAppSettings and throws
        // when the media details route is hosted outside AniSyncNavHost.
        CompositionLocalProvider(
            LocalAdaptiveInfo provides rememberAdaptiveInfo(),
            LocalAppSettings provides socialSessionViewModel.appSettings,
            LocalWhatsNew provides socialSessionViewModel.whatsNewStore,
            LocalMainNavBarInset provides 0.dp,
            LocalLinkPreviewProvider provides socialSessionViewModel.linkPreviewProvider,
            LocalRateLimitMonitor provides socialSessionViewModel.rateLimitMonitor,
            LocalTitleLanguage provides socialSessionViewModel.appSettings.titleLanguage.value,
        ) {
            ProvideToastManager(toastManager = socialSessionViewModel.toastManager) {
                AniSyncMediaSocialTabContent(
                    mediaId = mediaId,
                    viewModelStoreOwner = viewModelStoreOwner,
                    onDiscussionClick = onDiscussionClick,
                    onViewAllDiscussions = onViewAllDiscussions,
                    onStartDiscussion = onStartDiscussion,
                    onWriteReview = onWriteReview,
                    onReviewClick = onReviewClick,
                    onUserClick = onUserClick,
                )
            }
        }
    } else {
        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            AppCircularProgressIndicator()
        }
    }
}

@Composable
private fun AniSyncMediaSocialTabContent(
    mediaId: Int,
    viewModelStoreOwner: ViewModelStoreOwner,
    onDiscussionClick: (ForumThread) -> Unit,
    onViewAllDiscussions: () -> Unit,
    onStartDiscussion: () -> Unit,
    onWriteReview: () -> Unit,
    onReviewClick: (MediaReview) -> Unit,
    onUserClick: (String) -> Unit,
) {
    val aniSyncDetailsViewModel: AniSyncMediaDetailsViewModel =
        hiltViewModel(viewModelStoreOwner = viewModelStoreOwner)
    val detailsState by aniSyncDetailsViewModel.uiState.collectAsStateWithLifecycle()
    val following by aniSyncDetailsViewModel.following.collectAsStateWithLifecycle()
    val hasMoreFollowing by aniSyncDetailsViewModel.hasMoreFollowing.collectAsStateWithLifecycle()
    val discussions by aniSyncDetailsViewModel.discussions.collectAsStateWithLifecycle()
    val discussionsLoad by aniSyncDetailsViewModel.discussionsLoad.collectAsStateWithLifecycle()
    val details = (detailsState as? AniSyncDetailsUiState.Success)?.details

    LaunchedEffect(mediaId) {
        aniSyncDetailsViewModel.ensureSocialLoaded()
    }

    AniSyncMediaSocialTab(
        mediaId = mediaId,
        details = details,
        following = following,
        hasMoreFollowing = hasMoreFollowing,
        discussions = discussions,
        discussionsLoad = discussionsLoad,
        onRetryDiscussions = { aniSyncDetailsViewModel.retryDiscussions() },
        onDiscussionClick = onDiscussionClick,
        onViewAllDiscussions = onViewAllDiscussions,
        onStartDiscussion = onStartDiscussion,
        onWriteReview = onWriteReview,
        onReviewClick = onReviewClick,
        onUserClick = onUserClick,
    )
}

/**
 * The Social tab body is ported from AniSync's MediaDetailsScreen.kt at
 * 848b67e1dcf01ecf17584df690ffef101c1abdb0. The original AniSync cards,
 * section headers, icons, strings, dimensions, sheets and data models are reused.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AniSyncMediaSocialTab(
    mediaId: Int,
    details: MediaDetails?,
    following: List<MediaFollowingEntry>,
    hasMoreFollowing: Boolean,
    discussions: List<ForumThread>,
    discussionsLoad: PreviewLoad,
    onRetryDiscussions: () -> Unit,
    onDiscussionClick: (ForumThread) -> Unit,
    onViewAllDiscussions: () -> Unit,
    onStartDiscussion: () -> Unit,
    onWriteReview: () -> Unit,
    onReviewClick: (MediaReview) -> Unit,
    onUserClick: (String) -> Unit,
) {
    var showAllFollowingSheet by remember(mediaId) { mutableStateOf(false) }
    var showAllReviewsSheet by remember(mediaId) { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Following — list of followed users' status for this media.
        if (following.isNotEmpty()) {
            Column {
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_extra_large)))
                SectionHeader(
                    title = stringResource(R.string.section_following),
                    level = HeaderLevel.Section,
                    onActionClick = if (hasMoreFollowing) {
                        { showAllFollowingSheet = true }
                    } else null
                )
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_medium)))
                val followingRowHeight = 104.dp
                LazyRow(
                    contentPadding = PaddingValues(horizontal = dimensionResource(R.dimen.spacing_large)),
                    horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_medium))
                ) {
                    items(
                        items = following.chunked(2),
                        key = { pair -> "follow_${pair.first().userId}" }
                    ) { pair ->
                        Column(
                            modifier = Modifier.fillParentMaxWidth(0.88f),
                            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_small))
                        ) {
                            pair.forEach { entry ->
                                FollowingRow(
                                    entry = entry,
                                    mediaType = details?.type,
                                    onClick = {
                                        onUserClick(ProfileHandoffs.offered(entry.userName, entry.userAvatarUrl))
                                    },
                                    modifier = Modifier.height(followingRowHeight)
                                )
                            }
                            if (pair.size == 1) Spacer(modifier = Modifier.height(followingRowHeight))
                        }
                    }
                }
            }
        }

        // Reviews — the same AniSync review cards and full review list sheet.
        val displayReviews = remember(details?.reviews, details?.id, details?.bannerUrl, details?.coverColor) {
            details?.let { current ->
                current.reviews.distinctBy { it.id }.take(5).map { review ->
                    review.copy(
                        mediaId = current.id,
                        mediaTitle = current.titleUserPreferred,
                        mediaTitles = TitleSet(
                            current.titleRomaji,
                            current.titleEnglish,
                            current.titleNative,
                            current.titleUserPreferred
                        ),
                        mediaCoverUrl = current.coverUrl,
                        mediaCover = current.cover,
                        mediaBannerUrl = current.bannerUrl,
                        mediaCoverColor = current.coverColor
                    )
                }
            }.orEmpty()
        }
        val canReview = details != null && details.isReviewBlocked != true
        if (details != null && (displayReviews.isNotEmpty() || canReview)) {
            Column {
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_extra_large)))
                SectionHeader(
                    title = stringResource(R.string.section_reviews),
                    level = HeaderLevel.Section,
                    onActionClick = if (displayReviews.size >= 5) {
                        { showAllReviewsSheet = true }
                    } else null,
                    trailingContent = if (canReview) {
                        {
                            IconButton(onClick = onWriteReview) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = stringResource(R.string.cd_write_review),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    } else null
                )
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_medium)))
            }
            displayReviews.forEach { review ->
                ReviewCard(
                    review = review,
                    onClick = { onReviewClick(review) },
                    onUserClick = onUserClick,
                    showBanner = false,
                    modifier = Modifier
                        .padding(horizontal = dimensionResource(R.dimen.spacing_large))
                        .padding(bottom = dimensionResource(R.dimen.spacing_normal))
                )
            }
        }

        // Discussions — forum threads tagged with this media as a mediaCategory.
        Column {
            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_extra_large)))
            SectionHeader(
                title = stringResource(R.string.forum_discussions_title),
                level = HeaderLevel.Section,
                onActionClick = if (discussions.isNotEmpty() && details != null) onViewAllDiscussions else null,
                trailingContent = if (details != null) {
                    {
                        IconButton(onClick = onStartDiscussion) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = stringResource(R.string.forum_discussions_start),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                } else null
            )
            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_medium)))
            if (discussions.isEmpty()) {
                when (discussionsLoad) {
                    PreviewLoad.Loading -> Box(
                        modifier = Modifier.fillMaxWidth()
                            .padding(vertical = dimensionResource(R.dimen.spacing_large)),
                        contentAlignment = Alignment.Center
                    ) { AppCircularProgressIndicator() }
                    PreviewLoad.Failed -> Column(
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = dimensionResource(R.dimen.spacing_large)),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.forum_discussions_error),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = onRetryDiscussions) {
                            Text(stringResource(R.string.retry))
                        }
                    }
                    PreviewLoad.Loaded -> Text(
                        text = stringResource(R.string.forum_discussions_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = dimensionResource(R.dimen.spacing_large))
                    )
                }
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_medium)))
            }
        }
        discussions.forEach { thread ->
            AniSyncDiscussionPreviewRow(
                thread = thread,
                onClick = { onDiscussionClick(thread) },
                modifier = Modifier
                    .padding(horizontal = dimensionResource(R.dimen.spacing_large))
                    .padding(bottom = dimensionResource(R.dimen.spacing_normal))
            )
        }
    }

    if (showAllFollowingSheet) {
        FollowingListSheet(
            mediaId = mediaId,
            mediaType = details?.type,
            onDismiss = { showAllFollowingSheet = false },
            onUserClick = onUserClick
        )
    }
    if (showAllReviewsSheet) {
        ReviewsListSheet(
            mediaId = mediaId,
            onDismiss = { showAllReviewsSheet = false },
            onReviewClick = { review -> onReviewClick(review) },
            onUserClick = onUserClick
        )
    }
}

private const val RykoMediaDiscussionsSource = "media_discussions"

@Composable
private fun AniSyncDiscussionPreviewRow(
    thread: ForumThread,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val morph = rememberMorphSource(Morphs.THREAD, thread.id, RykoMediaDiscussionsSource)
    MorphCardHost(modifier = modifier) {
        Card(
            onClick = {
                ThreadHandoffs.offer(thread)
                morph?.offer()
                onClick()
            },
            modifier = Modifier
                .fillMaxWidth()
                .morphCard(morph?.key, RoundedCornerShape(16.dp), MaterialTheme.colorScheme.surfaceContainerLow),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = thread.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        UserAvatar(
                            url = thread.authorAvatarUrl,
                            contentDescription = thread.authorName,
                            size = 28.dp
                        )
                        Text(
                            text = thread.authorName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AniSyncDiscussionStat(icon = Icons.Outlined.ChatBubbleOutline, value = thread.replyCount)
                        AniSyncDiscussionStat(icon = Icons.Outlined.FavoriteBorder, value = thread.likeCount)
                    }
                }
            }
        }
    }
}

@Composable
private fun AniSyncDiscussionStat(icon: ImageVector, value: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
