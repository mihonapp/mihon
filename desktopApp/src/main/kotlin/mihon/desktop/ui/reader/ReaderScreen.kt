package mihon.desktop.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.desktop.DesktopAppContainer
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    container: DesktopAppContainer,
    mangaId: Long,
    chapterId: Long,
    onBack: () -> Unit,
) {
    var manga by remember(mangaId) { mutableStateOf<Manga?>(null) }
    var chapter by remember(chapterId) { mutableStateOf<Chapter?>(null) }

    LaunchedEffect(mangaId, chapterId) {
        withContext(Dispatchers.IO) {
            manga = runCatching { container.mangaRepository.getMangaById(mangaId) }.getOrNull()
            chapter = runCatching { container.chapterRepository.getChapterById(chapterId) }.getOrNull()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = manga?.title ?: "Leitor",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                        )
                        chapter?.let {
                            Text(
                                text = it.name,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Voltar",
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Leitor Desktop",
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                text = "Mangá #$mangaId • Capítulo #$chapterId",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "O leitor completo (Paginado + Webtoon) será integrado na próxima etapa.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
