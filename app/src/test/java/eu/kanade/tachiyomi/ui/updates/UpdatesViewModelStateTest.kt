package eu.kanade.tachiyomi.ui.updates

import eu.kanade.presentation.updates.UpdatesUiModel
import eu.kanade.tachiyomi.data.download.model.Download
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.domain.updates.model.UpdatesWithRelations
import kotlin.time.Instant

class UpdatesViewModelStateTest {
    @Test
    fun `headers follow the upload date when sorting by upload`() {
        val state = UpdatesViewModel.State(
            items = listOf(
                item(mangaId = 1, chapterId = 1, fetch = "2026-11-28T12:00:00Z", upload = "2026-11-30T12:00:00Z"),
                item(mangaId = 2, chapterId = 2, fetch = "2026-11-30T12:00:00Z", upload = "2026-11-29T12:00:00Z"),
                item(mangaId = 3, chapterId = 3, fetch = "2026-11-28T12:00:00Z", upload = "2026-11-28T12:00:00Z"),
            ),
            sortByTime = false,
        )

        val headers = state.getUiModel().filterIsInstance<UpdatesUiModel.Header>()

        headers shouldHaveSize 3
        headers.map { it.date }.distinct().size shouldBe headers.size
    }

    private fun item(mangaId: Long, chapterId: Long, fetch: String, upload: String) = UpdatesItem(
        update = UpdatesWithRelations(
            mangaId = mangaId,
            mangaTitle = "Manga $mangaId",
            chapterId = chapterId,
            chapterName = "Chapter $chapterId",
            scanlator = null,
            chapterUrl = "/$chapterId",
            read = false,
            bookmark = false,
            lastPageRead = 0,
            sourceId = 1,
            dateUpload = Instant.parse(upload),
            dateFetch = Instant.parse(fetch),
            coverData = MangaCover(mangaId, 1, true, null, null),
        ),
        downloadStateProvider = { Download.State.NOT_DOWNLOADED },
        downloadProgressProvider = { 0 },
    )
}
