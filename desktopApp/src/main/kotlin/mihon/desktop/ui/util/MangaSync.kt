package mihon.desktop.ui.util

import eu.kanade.tachiyomi.network.interceptor.CloudflareChallengeException
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.desktop.DesktopAppContainer
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterRemoteUpdate
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaRemoteUpdate
import tachiyomi.domain.manga.model.MangaUpdate
import kotlin.time.Clock
import kotlin.time.Instant

fun Throwable.findCloudflareChallenge(): CloudflareChallengeException? {
    var current: Throwable? = this
    while (current != null) {
        if (current is CloudflareChallengeException) return current
        current = current.cause
    }
    return null
}

fun Manga.toSManga(): SManga = SManga.create().apply {
    url = this@toSManga.url
    title = this@toSManga.title
    artist = this@toSManga.artist
    author = this@toSManga.author
    description = this@toSManga.description
    genre = this@toSManga.genre?.joinToString(", ")
    status = this@toSManga.status.toInt()
    thumbnail_url = this@toSManga.thumbnailUrl
    update_strategy = this@toSManga.updateStrategy
    initialized = this@toSManga.initialized
    memo = this@toSManga.memo
}

fun Chapter.toSChapter(): SChapter = SChapter.create().apply {
    url = this@toSChapter.url
    name = this@toSChapter.name
    chapter_number = this@toSChapter.chapterNumber.toFloat()
    scanlator = this@toSChapter.scanlator
    date_upload = this@toSChapter.dateUpload?.toEpochMilliseconds() ?: 0L
    memo = this@toSChapter.memo
}

fun SManga.toDomainManga(sourceId: Long): Manga = Manga.create().copy(
    source = sourceId,
    url = url,
    title = title.ifBlank { url },
    artist = artist,
    author = author,
    description = description,
    genre = getGenres(),
    status = status.toLong(),
    thumbnailUrl = thumbnail_url,
    updateStrategy = update_strategy,
    initialized = initialized,
    memo = memo,
)

/** Returns the stored entry of a source result, creating it when the manga is new. */
suspend fun saveNetworkManga(container: DesktopAppContainer, sourceId: Long, sManga: SManga): Manga {
    return withContext(Dispatchers.IO) {
        container.mangaRepository.getMangaByUrlAndSourceId(url = sManga.url, sourceId = sourceId)
            ?: container.mangaRepository.insertNetworkManga(listOf(sManga.toDomainManga(sourceId))).first()
    }
}

data class MangaSyncResult(
    val addedChapters: Int,
    val totalChapters: Int,
)

suspend fun syncMangaFromSource(
    container: DesktopAppContainer,
    manga: Manga,
    fetchDetails: Boolean = true,
    fetchChapters: Boolean = true,
): MangaSyncResult = withContext(Dispatchers.IO) {
    val source = container.sourceManager.get(manga.source)
        ?: throw IllegalStateException("Fonte não instalada (ID ${manga.source}).")

    val existingChapters = container.chapterRepository.getChapterByMangaId(manga.id)
    val update = source.getMangaUpdate(
        manga = manga.toSManga(),
        chapters = existingChapters.map { it.toSChapter() },
        fetchDetails = fetchDetails,
        fetchChapters = fetchChapters,
    )

    val now = Clock.System.now()

    if (fetchDetails) {
        val remoteManga = update.manga
        val _ = container.mangaRepository.updateRemote(
            MangaRemoteUpdate(
                id = manga.id,
                title = remoteManga.title.takeIf { it.isNotBlank() } ?: manga.title,
                author = remoteManga.author ?: manga.author,
                artist = remoteManga.artist ?: manga.artist,
                description = remoteManga.description ?: manga.description,
                genre = remoteManga.getGenres() ?: manga.genre,
                status = remoteManga.status.toLong(),
                thumbnailUrl = remoteManga.thumbnail_url ?: manga.thumbnailUrl,
                updateStrategy = remoteManga.update_strategy,
                memo = remoteManga.memo,
                initialized = true,
                coverLastModified = now,
            ),
        )
    }

    var addedCount = 0
    if (fetchChapters) {
        val existingByUrl = existingChapters.associateBy { it.url }
        val remoteUrls = HashSet<String>()
        val added = mutableListOf<Chapter>()
        val updated = mutableListOf<ChapterRemoteUpdate>()

        update.chapters.forEachIndexed { index, remoteChapter ->
            if (!remoteUrls.add(remoteChapter.url)) return@forEachIndexed
            val dateUpload = remoteChapter.date_upload
                .takeIf { it > 0L }
                ?.let(Instant::fromEpochMilliseconds)
            val normalizedScanlator = remoteChapter.scanlator?.ifBlank { null }
            val existing = existingByUrl[remoteChapter.url]

            if (existing != null) {
                updated.add(
                    ChapterRemoteUpdate(
                        id = existing.id,
                        name = remoteChapter.name,
                        scanlator = normalizedScanlator,
                        chapterNumber = remoteChapter.chapter_number.toDouble(),
                        dateUpload = dateUpload,
                        sourceOrder = index.toLong(),
                        memo = remoteChapter.memo,
                    ),
                )
            } else {
                added.add(
                    Chapter(
                        id = -1L,
                        mangaId = manga.id,
                        read = false,
                        bookmark = false,
                        lastPageRead = 0,
                        dateFetch = now,
                        sourceOrder = index.toLong(),
                        url = remoteChapter.url,
                        name = remoteChapter.name,
                        dateUpload = dateUpload,
                        chapterNumber = remoteChapter.chapter_number.toDouble(),
                        scanlator = normalizedScanlator,
                        memo = remoteChapter.memo,
                    ),
                )
            }
        }

        val removedIds = if (remoteUrls.isNotEmpty()) {
            existingChapters
                .filter { it.url !in remoteUrls }
                .map { it.id }
        } else {
            emptyList()
        }

        val _ = container.chapterRepository.updateFromRemote(
            removedIds = removedIds,
            added = added,
            updated = updated,
        )
        addedCount = added.size
    }

    val _ = container.mangaRepository.update(
        MangaUpdate(manga.id) {
            lastUpdate = now
        },
    )

    MangaSyncResult(
        addedChapters = addedCount,
        totalChapters = update.chapters.size,
    )
}

fun mangaStatusLabel(status: Long): String = when (status.toInt()) {
    SManga.ONGOING -> "Em andamento"
    SManga.COMPLETED -> "Completo"
    SManga.LICENSED -> "Licenciado"
    SManga.PUBLISHING_FINISHED -> "Publicação finalizada"
    SManga.CANCELLED -> "Cancelado"
    SManga.ON_HIATUS -> "Em hiato"
    else -> "Desconhecido"
}
