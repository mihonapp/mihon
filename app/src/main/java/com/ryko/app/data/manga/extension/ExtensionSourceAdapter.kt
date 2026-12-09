package com.ryko.app.data.manga.extension

import com.ryko.app.data.manga.ChapterEntity
import com.ryko.app.data.manga.MangaDao
import com.ryko.app.data.manga.MangaEntity
import com.ryko.app.data.manga.MangaSourceEntity

data class ExtensionSourceKey(val packageName: String, val sourceId: Long) {
    companion object {
        fun parse(value: String): ExtensionSourceKey? {
            val separator = value.lastIndexOf(':')
            if (separator <= 0 || separator == value.lastIndex) return null
            val packageName = value.substring(0, separator)
            val sourceId = value.substring(separator + 1).toLongOrNull() ?: return null
            val parts = packageName.split('.')
            val validPackage = parts.size >= 2 && parts.all { part ->
                part.isNotEmpty() && part.first().isLetter() && part.all { it.isLetterOrDigit() || it == '_' }
            }
            if (!validPackage || sourceId <= 0L) return null
            return ExtensionSourceKey(packageName, sourceId)
        }
    }
}

/**
 * Engine-neutral contract implemented by the Yokai-compatible runtime in a later stage.
 * Keeping extension-lib types behind this boundary prevents its Rx/OkHttp/Koin stack from
 * leaking into Ryko's Room/Hilt/Compose application.
 */
interface MangaExtensionSourceClient {
    suspend fun search(source: MangaSourceEntity, query: String, page: Int): List<ExtensionManga>
    suspend fun popular(source: MangaSourceEntity, page: Int): List<ExtensionManga>
    suspend fun latest(source: MangaSourceEntity, page: Int): List<ExtensionManga>
    suspend fun details(source: MangaSourceEntity, manga: MangaEntity): ExtensionManga
    suspend fun chapters(source: MangaSourceEntity, manga: MangaEntity): List<ExtensionChapter>
    suspend fun pages(
        source: MangaSourceEntity,
        manga: MangaEntity,
        chapter: ChapterEntity
    ): List<ExtensionPage>
}

data class ExtensionManga(
    val url: String,
    val title: String,
    val description: String = "",
    val coverUrl: String? = null,
    val author: String? = null,
    val artist: String? = null,
    val genres: List<String> = emptyList(),
    val status: String = "UNKNOWN"
)

data class ExtensionChapter(
    val url: String,
    val name: String,
    val chapterNumber: Float? = null,
    val scanlator: String? = null,
    val uploadDate: Long = 0L,
    val sourceOrder: Int = 0
)

data class ExtensionPage(
    val index: Int,
    val imageUrl: String,
    val pageUrl: String? = null
)

/**
 * Validates that a source is explicitly safe, enabled, and belongs to a trusted,
 * enabled repository before any extension runtime call is made.
 */
class ExtensionSourceAdapter(
    private val dao: MangaDao,
    private val client: MangaExtensionSourceClient
) {
    suspend fun search(sourceId: String, query: String, page: Int = 1): List<MangaEntity> {
        require(page > 0) { "Page must be greater than zero." }
        val source = requireUsableSource(sourceId)
        return client.search(source, query, page).map { it.toEntity(source.id) }
    }

    suspend fun popular(sourceId: String, page: Int = 1): List<MangaEntity> {
        require(page > 0) { "Page must be greater than zero." }
        val source = requireUsableSource(sourceId)
        return client.popular(source, page).map { it.toEntity(source.id) }
    }

    suspend fun latest(sourceId: String, page: Int = 1): List<MangaEntity> {
        require(page > 0) { "Page must be greater than zero." }
        val source = requireUsableSource(sourceId)
        return client.latest(source, page).map { it.toEntity(source.id) }
    }

    suspend fun refreshManga(mangaId: Long): MangaEntity {
        val current = dao.getManga(mangaId)
            ?: throw IllegalArgumentException("Manga was not found.")
        val source = requireUsableSource(current.sourceId)
        val details = client.details(source, current)
        require(details.url == current.sourceUrl) {
            "The source returned a different manga URL while refreshing details."
        }
        dao.upsertManga(details.toEntity(source.id).copy(id = current.id))
        val refreshed = dao.getManga(current.id) ?: current

        val chapters = client.chapters(source, refreshed).mapIndexed { index, chapter ->
            ChapterEntity(
                mangaId = refreshed.id,
                sourceUrl = chapter.url,
                name = chapter.name,
                chapterNumber = chapter.chapterNumber,
                scanlator = chapter.scanlator,
                uploadDate = chapter.uploadDate,
                sourceOrder = chapter.sourceOrder.takeIf { it != 0 } ?: index
            )
        }
        dao.refreshChapters(refreshed.id, chapters)
        return refreshed
    }

    suspend fun pages(chapterId: Long): List<ExtensionPage> {
        val chapter = dao.getChapter(chapterId)
            ?: throw IllegalArgumentException("Chapter was not found.")
        val manga = dao.getManga(chapter.mangaId)
            ?: throw IllegalArgumentException("Manga was not found.")
        val source = requireUsableSource(manga.sourceId)
        return client.pages(source, manga, chapter).sortedBy { it.index }
    }

    private suspend fun requireUsableSource(sourceId: String): MangaSourceEntity {
        val source = dao.getSource(sourceId)
            ?: throw IllegalStateException("This manga source is no longer available.")
        require(source.isEnabled && !source.isNsfw) {
            "This source is disabled or is not allowed in this safe-content build."
        }
        val key = ExtensionSourceKey.parse(source.id)
            ?: throw IllegalStateException("The source identifier is invalid.")
        require(key.packageName == source.packageName && key.sourceId.toString() == source.sourceKey) {
            "The source identifier does not match its stored extension identity."
        }
        val repositoryId = source.repositoryId
            ?: throw IllegalStateException("This source is not linked to a trusted repository.")
        val repository = dao.getExtensionRepository(repositoryId)
            ?: throw IllegalStateException("The source repository is no longer available.")
        require(repository.enabled && repository.isTrusted) {
            "Enable and trust this source repository before using it."
        }
        return source
    }

    private fun ExtensionManga.toEntity(sourceId: String) = MangaEntity(
        sourceId = sourceId,
        sourceUrl = url,
        title = title,
        description = description,
        coverUrl = coverUrl,
        author = author,
        artist = artist,
        genres = genres.joinToString(", "),
        status = status,
        initialized = true,
        lastUpdatedAt = System.currentTimeMillis()
    )
}
