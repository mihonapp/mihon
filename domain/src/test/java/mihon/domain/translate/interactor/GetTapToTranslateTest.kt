package mihon.domain.translate.interactor

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import mihon.domain.translate.model.TapToTranslateChoice
import mihon.domain.translate.model.TapToTranslateDefault
import mihon.domain.translate.model.TapToTranslateScope
import mihon.domain.translate.repository.TapToTranslateRepository
import mihon.domain.translate.service.TapToTranslatePreferences
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.category.repository.CategoryRepository
import tachiyomi.domain.manga.model.Manga
import kotlin.time.Instant

class GetTapToTranslateTest {

    private val preferences = TapToTranslatePreferences(InMemoryPreferenceStore())
    private val repository = mockk<TapToTranslateRepository> {
        coEvery { getChoice(any()) } returns TapToTranslateChoice()
        coEvery { isEnglishManga(any()) } returns false
    }
    private val categoryRepository = mockk<CategoryRepository> {
        coEvery { getCategoriesByMangaId(any()) } returns emptyList()
    }
    private val getTapToTranslate = GetTapToTranslate(
        repository = repository,
        preferences = preferences,
        mangaRepository = mockk(),
        categoryRepository = categoryRepository,
        sourceManager = mockk(),
    )
    private val manga = Manga.create().copy(
        id = 1,
        language = "ja",
        favoriteAt = Instant.fromEpochMilliseconds(1),
    )

    @Test
    fun `is off unless turned on`() = runTest {
        getTapToTranslate.await(manga).scope shouldBe TapToTranslateScope.Off
        preferences.enabledByDefault.set(TapToTranslateDefault.DownloadedChapters)
        getTapToTranslate.await(manga).scope shouldBe TapToTranslateScope.DownloadedChapters
        preferences.enabledByDefault.set(TapToTranslateDefault.All)
        getTapToTranslate.await(manga).scope shouldBe TapToTranslateScope.AllChapters
    }

    @Test
    fun `the choice for an entry wins over the default`() = runTest {
        coEvery { repository.getChoice(1) } returns TapToTranslateChoice(isEnabled = true)
        getTapToTranslate.await(manga).scope shouldBe TapToTranslateScope.AllChapters
        preferences.enabledByDefault.set(TapToTranslateDefault.All)
        coEvery { repository.getChoice(1) } returns TapToTranslateChoice(isEnabled = false)
        getTapToTranslate.await(manga).scope shouldBe TapToTranslateScope.Off
    }

    @Test
    fun `the default can be limited to categories of the library`() = runTest {
        preferences.enabledByDefault.set(TapToTranslateDefault.Categories)
        preferences.categories.set(setOf("7"))
        getTapToTranslate.await(manga).scope shouldBe TapToTranslateScope.Off
        coEvery { categoryRepository.getCategoriesByMangaId(1) } returns listOf(Category(7, "Raws", 0, 0))
        getTapToTranslate.await(manga).scope shouldBe TapToTranslateScope.AllChapters
        getTapToTranslate.await(manga.copy(favoriteAt = null)).scope shouldBe TapToTranslateScope.Off
    }

    @Test
    fun `the default leaves out entries that are already English`() = runTest {
        preferences.enabledByDefault.set(TapToTranslateDefault.All)
        getTapToTranslate.await(manga.copy(language = "en-us")).scope shouldBe TapToTranslateScope.Off
        coEvery { repository.isEnglishManga(1) } returns true
        getTapToTranslate.await(manga).scope shouldBe TapToTranslateScope.Off
    }
}
