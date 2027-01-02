package mihon.domain.translate.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import mihon.domain.translate.model.TapToTranslate
import mihon.domain.translate.model.TapToTranslateChoice
import mihon.domain.translate.model.TapToTranslateDefault
import mihon.domain.translate.model.TapToTranslateScope
import mihon.domain.translate.model.isEnglishLanguage
import mihon.domain.translate.repository.TapToTranslateRepository
import mihon.domain.translate.service.TapToTranslatePreferences
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.category.repository.CategoryRepository
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.source.model.legacyLang
import tachiyomi.domain.source.service.SourceManager

/** Gets whether the speech bubbles of an entry can be translated, from its own choice or else the settings. */
@Inject
class GetTapToTranslate(
    private val repository: TapToTranslateRepository,
    private val preferences: TapToTranslatePreferences,
    private val mangaRepository: MangaRepository,
    private val categoryRepository: CategoryRepository,
    private val sourceManager: SourceManager,
) {

    suspend fun await(manga: Manga): TapToTranslate {
        return resolve(
            manga = manga,
            choice = repository.getChoice(manga.id),
            default = preferences.enabledByDefault.get(),
            includedCategories = preferences.categories.get(),
            categories = categoryRepository.getCategoriesByMangaId(manga.id),
        )
    }

    fun subscribe(mangaId: Long): Flow<TapToTranslate> {
        return combine(
            mangaRepository.getMangaByIdAsFlow(mangaId),
            repository.getChoiceAsFlow(mangaId),
            preferences.enabledByDefault.changes(),
            preferences.categories.changes(),
            categoryRepository.getCategoriesByMangaIdAsFlow(mangaId),
            ::resolve,
        )
            .distinctUntilChanged()
    }

    private suspend fun resolve(
        manga: Manga,
        choice: TapToTranslateChoice,
        default: TapToTranslateDefault,
        includedCategories: Set<String>,
        categories: List<Category>,
    ): TapToTranslate {
        val scope = when (choice.isEnabled) {
            true -> TapToTranslateScope.AllChapters
            false -> TapToTranslateScope.Off
            null -> getDefaultScope(manga, default, includedCategories, categories)
        }
        return TapToTranslate(scope, choice.englishMangaId)
    }

    private suspend fun getDefaultScope(
        manga: Manga,
        default: TapToTranslateDefault,
        includedCategories: Set<String>,
        categories: List<Category>,
    ): TapToTranslateScope {
        val scope = when (default) {
            TapToTranslateDefault.All -> TapToTranslateScope.AllChapters
            TapToTranslateDefault.Categories -> {
                val categoryIds = categories.map { it.id }.ifEmpty { listOf(Category.UNCATEGORIZED_ID) }
                val isIncluded = manga.favorite && categoryIds.any { it.toString() in includedCategories }
                if (isIncluded) TapToTranslateScope.AllChapters else TapToTranslateScope.Off
            }
            TapToTranslateDefault.DownloadedChapters -> TapToTranslateScope.DownloadedChapters
            TapToTranslateDefault.None -> TapToTranslateScope.Off
        }
        if (scope == TapToTranslateScope.Off) return scope

        val language = manga.language ?: sourceManager.getOrStub(manga.source).legacyLang
        val isAlreadyEnglish = isEnglishLanguage(language) || repository.isEnglishManga(manga.id)
        return if (isAlreadyEnglish) TapToTranslateScope.Off else scope
    }
}
