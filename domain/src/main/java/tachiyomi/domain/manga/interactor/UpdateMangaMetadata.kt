package tachiyomi.domain.manga.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository

@Inject
class UpdateMangaMetadata(
    private val mangaRepository: MangaRepository,
) {

    suspend operator fun invoke(
        mangaId: Long,
        title: String?,
        author: String?,
        artist: String?,
        description: String?,
        genre: List<String>?,
        status: MangaStatus?,
    ): Boolean {
        return mangaRepository.update(
            MangaUpdate(mangaId) {
                customTitle = title
                customAuthor = author
                customArtist = artist
                customDescription = description
                customGenre = genre
                customStatus = status
            },
        )
    }
}
