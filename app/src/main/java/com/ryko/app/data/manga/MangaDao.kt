package com.ryko.app.data.manga

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MangaDao {
    @Query("SELECT * FROM mangas WHERE id = :id LIMIT 1")
    suspend fun getManga(id: Long): MangaEntity?

    @Query("SELECT * FROM mangas WHERE sourceId = :sourceId AND sourceUrl = :sourceUrl LIMIT 1")
    suspend fun findManga(sourceId: String, sourceUrl: String): MangaEntity?

    @Query("SELECT * FROM mangas WHERE inLibrary = 1 ORDER BY addedAt DESC")
    fun observeLibrary(): Flow<List<MangaEntity>>

    @Query("SELECT * FROM mangas WHERE title LIKE '%' || :query || '%' COLLATE NOCASE ORDER BY title COLLATE NOCASE")
    fun searchLocal(query: String): Flow<List<MangaEntity>>

    @Upsert
    suspend fun upsertManga(manga: MangaEntity)

    @Transaction
    suspend fun saveManga(manga: MangaEntity): Long {
        val existing = findManga(manga.sourceId, manga.sourceUrl)
        val stable = manga.copy(id = existing?.id ?: manga.id)
        upsertManga(stable)
        return if (stable.id != 0L) stable.id else findManga(manga.sourceId, manga.sourceUrl)?.id ?: 0L
    }

    @Upsert
    suspend fun upsertMangas(mangas: List<MangaEntity>)

    @Query("UPDATE mangas SET inLibrary = :inLibrary, addedAt = CASE WHEN :inLibrary = 1 THEN :now ELSE addedAt END WHERE id = :mangaId")
    suspend fun setInLibrary(mangaId: Long, inLibrary: Boolean, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM mangas WHERE id = :mangaId")
    suspend fun deleteManga(mangaId: Long)

    @Query("SELECT * FROM chapters WHERE mangaId = :mangaId ORDER BY sourceOrder ASC, uploadDate DESC")
    fun observeChapters(mangaId: Long): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE mangaId = :mangaId ORDER BY sourceOrder ASC, uploadDate DESC")
    suspend fun getChapters(mangaId: Long): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE id = :chapterId LIMIT 1")
    suspend fun getChapter(chapterId: Long): ChapterEntity?

    @Query("SELECT * FROM chapters WHERE mangaId = :mangaId AND sourceUrl = :sourceUrl LIMIT 1")
    suspend fun findChapter(mangaId: Long, sourceUrl: String): ChapterEntity?

    @Upsert
    suspend fun upsertChapter(chapter: ChapterEntity)

    @Upsert
    suspend fun upsertChapters(chapters: List<ChapterEntity>)

    @Transaction
    suspend fun refreshChapters(mangaId: Long, incoming: List<ChapterEntity>) {
        incoming.forEach { fresh ->
            val existing = findChapter(mangaId, fresh.sourceUrl)
            upsertChapter(
                fresh.copy(
                    id = existing?.id ?: fresh.id,
                    mangaId = mangaId,
                    isRead = existing?.isRead ?: fresh.isRead,
                    isBookmarked = existing?.isBookmarked ?: fresh.isBookmarked,
                    lastPageRead = existing?.lastPageRead ?: fresh.lastPageRead,
                    pageCount = maxOf(fresh.pageCount, existing?.pageCount ?: 0),
                    readAt = existing?.readAt ?: fresh.readAt
                )
            )
        }
    }

    @Query("UPDATE chapters SET isRead = :isRead, readAt = :readAt WHERE id = :chapterId")
    suspend fun setChapterRead(chapterId: Long, isRead: Boolean, readAt: Long? = if (isRead) System.currentTimeMillis() else null)

    @Query("UPDATE chapters SET lastPageRead = :page, pageCount = :pageCount WHERE id = :chapterId")
    suspend fun updatePageProgress(chapterId: Long, page: Int, pageCount: Int)

    @Query("UPDATE chapters SET isBookmarked = :bookmarked WHERE id = :chapterId")
    suspend fun setChapterBookmarked(chapterId: Long, bookmarked: Boolean)

    @Query("SELECT * FROM chapters WHERE mangaId = :mangaId AND (lastPageRead > 0 OR isRead = 1) ORDER BY COALESCE(readAt, uploadDate) DESC LIMIT 1")
    suspend fun getLastReadChapter(mangaId: Long): ChapterEntity?

    @Upsert
    suspend fun upsertHistory(entry: MangaHistoryEntity)

    @Query("SELECT * FROM manga_history WHERE mangaId = :mangaId ORDER BY readAt DESC")
    fun observeHistory(mangaId: Long): Flow<List<MangaHistoryEntity>>

    @Query("SELECT * FROM manga_categories ORDER BY `order`, name COLLATE NOCASE")
    fun observeCategories(): Flow<List<MangaCategoryEntity>>

    @Upsert
    suspend fun upsertCategory(category: MangaCategoryEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMangaToCategory(crossRef: MangaCategoryCrossRef)

    @Query("DELETE FROM manga_category_cross_ref WHERE mangaId = :mangaId AND categoryId = :categoryId")
    suspend fun removeMangaFromCategory(mangaId: Long, categoryId: Long)

    @Query("SELECT * FROM manga_extension_repositories ORDER BY name COLLATE NOCASE")
    fun observeExtensionRepositories(): Flow<List<MangaExtensionRepositoryEntity>>

    @Query("SELECT * FROM manga_extension_repositories")
    suspend fun getAllExtensionRepositories(): List<MangaExtensionRepositoryEntity>

    @Query("SELECT * FROM manga_extension_repositories WHERE id = :id LIMIT 1")
    suspend fun getExtensionRepository(id: String): MangaExtensionRepositoryEntity?

    @Query("SELECT * FROM manga_extension_repositories WHERE url = :url LIMIT 1")
    suspend fun getExtensionRepositoryByUrl(url: String): MangaExtensionRepositoryEntity?

    @Upsert
    suspend fun upsertExtensionRepository(repository: MangaExtensionRepositoryEntity)

    @Query("UPDATE manga_extension_repositories SET signingKeyFingerprint = :fingerprint, pendingSigningKeyFingerprint = NULL, isTrusted = 1, lastError = NULL WHERE id = :id")
    suspend fun trustExtensionRepository(id: String, fingerprint: String)

    @Query("UPDATE manga_extension_repositories SET enabled = :enabled WHERE id = :id")
    suspend fun setExtensionRepositoryEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM manga_extension_repositories WHERE id = :id")
    suspend fun deleteExtensionRepository(id: String)

    @Query("SELECT * FROM manga_extension_catalog_entries ORDER BY name COLLATE NOCASE")
    fun observeExtensionCatalogEntries(): Flow<List<MangaExtensionCatalogEntryEntity>>

    @Query("SELECT * FROM manga_extension_catalog_entries")
    suspend fun getAllExtensionCatalogEntries(): List<MangaExtensionCatalogEntryEntity>

    @Query("SELECT * FROM manga_extension_catalog_entries WHERE repositoryId = :repositoryId ORDER BY name COLLATE NOCASE")
    fun observeExtensionCatalogEntries(repositoryId: String): Flow<List<MangaExtensionCatalogEntryEntity>>

    @Query("SELECT * FROM manga_extension_catalog_entries WHERE repositoryId = :repositoryId AND packageName = :packageName LIMIT 1")
    suspend fun getExtensionCatalogEntry(repositoryId: String, packageName: String): MangaExtensionCatalogEntryEntity?

    @Query("DELETE FROM manga_extension_catalog_entries WHERE repositoryId = :repositoryId")
    suspend fun deleteExtensionCatalogEntries(repositoryId: String)

    @Upsert
    suspend fun upsertExtensionCatalogEntries(entries: List<MangaExtensionCatalogEntryEntity>)

    @Transaction
    suspend fun replaceExtensionCatalogEntries(repositoryId: String, entries: List<MangaExtensionCatalogEntryEntity>) {
        deleteExtensionCatalogEntries(repositoryId)
        if (entries.isNotEmpty()) upsertExtensionCatalogEntries(entries)
    }

    @Query("SELECT * FROM manga_sources WHERE isEnabled = 1 ORDER BY name COLLATE NOCASE")
    fun observeEnabledSources(): Flow<List<MangaSourceEntity>>

    @Query("SELECT * FROM manga_sources WHERE (:language IS NULL OR language = :language) ORDER BY name COLLATE NOCASE")
    fun observeSources(language: String?): Flow<List<MangaSourceEntity>>

    @Query("SELECT * FROM manga_sources WHERE id = :sourceId LIMIT 1")
    suspend fun getSource(sourceId: String): MangaSourceEntity?

    @Query("SELECT * FROM manga_sources WHERE repositoryId = :repositoryId")
    suspend fun getSourcesForRepository(repositoryId: String): List<MangaSourceEntity>

    @Upsert
    suspend fun upsertSource(source: MangaSourceEntity)

    @Upsert
    suspend fun upsertSources(sources: List<MangaSourceEntity>)

    @Query("DELETE FROM manga_sources WHERE repositoryId = :repositoryId")
    suspend fun deleteSourcesForRepository(repositoryId: String)

    @Transaction
    suspend fun replaceRepositorySources(repositoryId: String, incoming: List<MangaSourceEntity>) {
        val previous = getSourcesForRepository(repositoryId).associateBy { it.id }
        val merged = incoming.map { fresh ->
            val old = previous[fresh.id]
            fresh.copy(
                repositoryId = repositoryId,
                isEnabled = old?.isEnabled ?: fresh.isEnabled,
                isInstalled = old?.isInstalled ?: fresh.isInstalled
            )
        }
        deleteSourcesForRepository(repositoryId)
        if (merged.isNotEmpty()) upsertSources(merged)
    }

    @Query("UPDATE manga_sources SET isEnabled = :enabled WHERE id = :sourceId")
    suspend fun setSourceEnabled(sourceId: String, enabled: Boolean)

    @Query("UPDATE manga_sources SET isInstalled = 0")
    suspend fun clearInstalledSourceFlags()

    @Query("UPDATE manga_sources SET isInstalled = :installed WHERE packageName = :packageName")
    suspend fun setPackageInstalled(packageName: String, installed: Boolean)

    @Upsert
    suspend fun upsertAniListMapping(mapping: AniListMangaSourceMappingEntity)

    @Query("SELECT * FROM anilist_manga_source_mapping WHERE anilistMediaId = :mediaId LIMIT 1")
    suspend fun getAniListMapping(mediaId: Int): AniListMangaSourceMappingEntity?

    @Query("SELECT * FROM anilist_manga_source_mapping WHERE mangaId = :mangaId LIMIT 1")
    suspend fun getAniListMappingForManga(mangaId: Long): AniListMangaSourceMappingEntity?
}
