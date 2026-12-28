package eu.kanade.domain.manga.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.domain.manga.model.TranslationFlags
import eu.kanade.tachiyomi.ui.reader.setting.ReaderOrientation
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import mihon.core.translation.TranslationModel
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository

@Inject
class SetMangaViewerFlags(
    private val mangaRepository: MangaRepository,
) {

    suspend fun awaitSetReadingMode(id: Long, flag: Long) {
        val manga = mangaRepository.getMangaById(id)
        val _ = mangaRepository.update(
            MangaUpdate(id) {
                viewerFlags = manga.viewerFlags.setFlag(flag, ReadingMode.MASK.toLong())
            },
        )
    }

    suspend fun awaitSetOrientation(id: Long, flag: Long) {
        val manga = mangaRepository.getMangaById(id)
        val _ = mangaRepository.update(
            MangaUpdate(id) {
                viewerFlags = manga.viewerFlags.setFlag(flag, ReaderOrientation.MASK.toLong())
            },
        )
    }

    suspend fun awaitSetTranslatePages(id: Long, translatePages: Boolean?) {
        val flag = TranslationFlags.translatePages[translatePages] ?: 0
        awaitSetFlag(id, flag, TranslationFlags.TRANSLATE_PAGES_MASK)
    }

    suspend fun awaitSetShowTranslationStatus(id: Long, showStatus: Boolean?) {
        val flag = TranslationFlags.showStatus[showStatus] ?: 0
        awaitSetFlag(id, flag, TranslationFlags.SHOW_STATUS_MASK)
    }

    suspend fun awaitSetTranslationModel(id: Long, model: TranslationModel?) {
        val flag = TranslationFlags.model[model] ?: 0
        awaitSetFlag(id, flag, TranslationFlags.MODEL_MASK)
    }

    private suspend fun awaitSetFlag(id: Long, flag: Long, mask: Long) {
        val manga = mangaRepository.getMangaById(id)
        val _ = mangaRepository.update(
            MangaUpdate(id) {
                viewerFlags = manga.viewerFlags.setFlag(flag, mask)
            },
        )
    }

    private fun Long.setFlag(flag: Long, mask: Long): Long {
        return this and mask.inv() or (flag and mask)
    }
}
