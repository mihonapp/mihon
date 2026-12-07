package com.ryko.app.data.anilist

import android.content.Context
import com.ryko.app.data.news.AniListAccountEntryEntity
import com.ryko.app.data.news.RykoNewsDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

data class AniListSyncResult(val animeCount: Int, val mangaCount: Int)

class AniListSyncRepository(context: Context) {
    private val dao = RykoNewsDatabase.get(context.applicationContext).newsDao()

    suspend fun sync(token: String, userId: Int): AniListSyncResult = withContext(Dispatchers.IO) {
        require(token.isNotBlank()) { "AniList is not connected." }
        require(userId > 0) { "AniList account ID is invalid." }

        // Fetch every page before replacing local data, so a network failure never clears a list.
        val anime = fetchAll(token, userId, "ANIME")
        val manga = fetchAll(token, userId, "MANGA")

        dao.replaceAniListEntries("ANIME", anime)
        dao.replaceAniListEntries("MANGA", manga)
        AniListSyncResult(anime.size, manga.size)
    }

    private suspend fun fetchAll(
        token: String,
        userId: Int,
        mediaType: String
    ): List<AniListAccountEntryEntity> {
        val all = mutableListOf<AniListAccountEntryEntity>()
        var page = 1
        while (true) {
            val batch = AniListAccountApi.listPage(token, userId, mediaType, page)
            all += batch.map { entry ->
                AniListAccountEntryEntity(
                    mediaId = entry.mediaId,
                    mediaType = entry.mediaType,
                    entryId = entry.entryId,
                    title = entry.title,
                    cover = entry.cover,
                    status = entry.status,
                    score = entry.score,
                    progress = entry.progress,
                    progressVolumes = entry.progressVolumes,
                    repeat = entry.repeat,
                    priority = entry.priority,
                    notes = entry.notes,
                    isPrivate = entry.isPrivate,
                    hiddenFromStatusLists = entry.hiddenFromStatusLists,
                    customListsJson = JSONArray(entry.customLists).toString(),
                    syncedAt = System.currentTimeMillis()
                )
            }
            if (batch.size < 50) break
            page++
        }
        return all
    }

    suspend fun addEntry(token: String, mediaId: Int): Int {
        val viewer = AniListAccountApi.viewer(token)
        val existingId = AniListAccountApi.findListEntryId(token, viewer.id, mediaId)
        val entryId = existingId ?: AniListAccountApi.addToList(token, mediaId)
        sync(token, viewer.id)
        return entryId
    }

    suspend fun deleteEntry(token: String, mediaId: Int, mediaType: String) {
        val viewer = AniListAccountApi.viewer(token)
        val cached = dao.getAniListAccountEntry(mediaId, mediaType)
        val entryId = cached?.entryId
            ?: AniListAccountApi.findListEntryId(token, viewer.id, mediaId)
            ?: throw IllegalStateException("This title is not in your AniList library.")
        val deleted = AniListAccountApi.deleteListEntry(token, entryId)
        if (!deleted) throw IllegalStateException("AniList did not confirm the removal.")
        sync(token, viewer.id)
    }

    suspend fun toggleFavourite(token: String, mediaType: String, mediaId: Int): Boolean =
        AniListAccountApi.toggleFavourite(token, mediaType, mediaId)

    suspend fun saveEntry(
        token: String,
        existing: AniListAccountEntryEntity,
        status: String,
        score: Double,
        progress: Int,
        progressVolumes: Int,
        repeat: Int,
        priority: Int,
        isPrivate: Boolean,
        notes: String,
        hiddenFromStatusLists: Boolean,
        customLists: List<String>
    ) {
        val newEntryId = AniListAccountApi.saveListEntry(
            token = token,
            entryId = existing.entryId,
            mediaId = existing.mediaId,
            status = status,
            score = score,
            progress = progress.coerceAtLeast(0),
            progressVolumes = progressVolumes.coerceAtLeast(0),
            repeat = repeat.coerceAtLeast(0),
            priority = priority.coerceAtLeast(0),
            isPrivate = isPrivate,
            notes = notes,
            hiddenFromStatusLists = hiddenFromStatusLists,
            customLists = customLists
        )
        dao.upsertAniListAccountEntries(listOf(existing.copy(
            entryId = newEntryId,
            status = status,
            score = score,
            progress = progress.coerceAtLeast(0),
            progressVolumes = progressVolumes.coerceAtLeast(0),
            repeat = repeat.coerceAtLeast(0),
            priority = priority.coerceAtLeast(0),
            isPrivate = isPrivate,
            notes = notes,
            hiddenFromStatusLists = hiddenFromStatusLists,
            customListsJson = JSONArray(customLists).toString(),
            syncedAt = System.currentTimeMillis()
        )))
    }
}
