package eu.kanade.domain.manga.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository

@Inject
class SetMangaReaderJoinFlags(
    private val mangaRepository: MangaRepository,
) {

    suspend fun awaitUpdate(id: Long, transform: (viewerFlags: Long) -> Long) {
        val manga = mangaRepository.getMangaById(id)
        mangaRepository.update(
            MangaUpdate(id) {
                viewerFlags = transform(manga.viewerFlags)
            },
        )
    }
}
