package com.ryko.app.data.library

import android.content.Context
import com.ryko.app.data.anilist.AniMedia
import com.ryko.app.data.news.MediaLibraryEntity
import com.ryko.app.data.news.RykoNewsDatabase
import kotlinx.coroutines.flow.Flow

class LibraryRepository(context: Context) {
    private val dao = RykoNewsDatabase.get(context.applicationContext).newsDao()

    fun observeItems(): Flow<List<MediaLibraryEntity>> = dao.observeMediaLibrary()
    suspend fun getItem(mediaId: Int): MediaLibraryEntity? = dao.getMediaLibraryItem(mediaId)

    suspend fun save(media: AniMedia, status: String, isFavourite: Boolean) {
        val existing = dao.getMediaLibraryItem(media.id)
        dao.upsertMediaLibrary(
            MediaLibraryEntity(
                mediaId = media.id,
                mediaType = media.type,
                title = media.title,
                cover = media.cover,
                status = status,
                isFavourite = isFavourite,
                savedAt = existing?.savedAt ?: System.currentTimeMillis(),
            )
        )
    }

    suspend fun updateStatus(mediaId: Int, status: String) =
        dao.updateMediaLibraryStatus(mediaId, status)

    suspend fun remove(mediaId: Int) = dao.deleteMediaLibraryItem(mediaId)
}
