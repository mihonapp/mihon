package tachiyomi.domain.manga.service

import tachiyomi.domain.manga.model.MangaTracker

interface TrackerUrlResolver {
    val mangaTracker: MangaTracker

    val name: String

    fun getLogo(): Int

    fun url(remoteId: String): String?
}
