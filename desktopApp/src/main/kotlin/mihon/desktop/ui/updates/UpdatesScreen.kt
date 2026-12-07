package mihon.desktop.ui.updates

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import mihon.desktop.DesktopAppContainer
import mihon.desktop.ui.components.DesktopVerticalScrollbar
import mihon.desktop.ui.util.findCloudflareChallenge
import mihon.desktop.ui.util.syncMangaFromSource
import tachiyomi.domain.updates.model.UpdatesWithRelations
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

private val UPDATE_DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy")

@Composable
fun UpdatesScreen(
    container: DesktopAppContainer,
    onOpenManga: (Long) -> Unit,
    onOpenChapter: (Long, Long) -> Unit,
    onShowMessage: (String) -> Unit,
    onCloudflareChallenge: (url: String, onRetry: () -> Unit) -> Unit,
) {
    val updatesFlow = remember {
        container.getUpdates.subscribe(
            instant = Clock.System.now() - 90.days,
            unread = null,
            started = null,
            bookmarked = null,
            hideExcludedScanlators = false,
            includedCategories = emptyList(),
            excludedCategories = emptyList(),
        )
    }
    val updates by updatesFlow.collectAsState(initial = emptyList())

    val scope = rememberCoroutineScope()
    var isUpdating by remember { mutableStateOf(false) }

    fun refreshLibrary() {
        if (isUpdating) return
        scope.launch {
            isUpdating = true
            var updatedCount = 0
            var newChapters = 0
            var failures = 0
            var firstChallengeUrl: String? = null

            try {
                val favorites = container.getFavorites.await()
                for (manga in favorites) {
                    try {
                        val result = syncMangaFromSource(container, manga)
                        updatedCount++
                        newChapters += result.addedChapters
                    } catch (e: Exception) {
                        val challenge = e.findCloudflareChallenge()
                        if (challenge != null && firstChallengeUrl == null) {
                            firstChallengeUrl = challenge.url
                        }
                        failures++
                    }
                }
                val summary = buildString {
                    append("Biblioteca atualizada: $updatedCount mangá(s), +$newChapters capítulo(s)")
                    if (failures > 0) append(" ($failures falha(s))")
                }
                onShowMessage(summary)
                firstChallengeUrl?.let { url ->
                    onCloudflareChallenge(url) { refreshLibrary() }
                }
            } finally {
                isUpdating = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Atualizações",
                style = MaterialTheme.typography.headlineMedium,
            )

            FilledTonalButton(
                onClick = { refreshLibrary() },
                enabled = !isUpdating,
            ) {
                if (isUpdating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isUpdating) "Atualizando..." else "Atualizar Biblioteca")
            }
        }

        if (updates.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.NewReleases,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Nenhuma atualização recente",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Clique em \"Atualizar Biblioteca\" para verificar novos capítulos.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            val grouped = remember(updates) {
                updates.groupBy { item ->
                    Instant.ofEpochMilli(item.dateFetch.toEpochMilliseconds())
                        .atZone(ZoneId.systemDefault())
                        .format(UPDATE_DATE_FORMATTER)
                }
            }

            val listState = rememberLazyListState()
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(end = 12.dp, bottom = 24.dp),
                ) {
                    grouped.forEach { (dateLabel, itemsForDate) ->
                        item(key = "date_$dateLabel") {
                            Text(
                                text = dateLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
                            )
                        }
                        items(itemsForDate, key = { it.chapterId }) { item ->
                            UpdateRow(
                                item = item,
                                onCoverClick = { onOpenManga(item.mangaId) },
                                onClick = { onOpenChapter(item.mangaId, item.chapterId) },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }

                DesktopVerticalScrollbar(
                    listState = listState,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun UpdateRow(
    item: UpdatesWithRelations,
    onCoverClick: () -> Unit,
    onClick: () -> Unit,
) {
    val contentAlpha = if (item.read) 0.55f else 1f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .width(44.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onCoverClick),
        ) {
            val coverUrl = item.coverData.url
            if (!coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = item.mangaTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Book,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .alpha(contentAlpha),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.mangaTitle,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val details = buildList {
                add(item.chapterName)
                if (!item.read && item.lastPageRead > 0) {
                    add("Pág. ${item.lastPageRead + 1}")
                }
            }.joinToString(" • ")
            Text(
                text = details,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (item.read) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "Lido",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
