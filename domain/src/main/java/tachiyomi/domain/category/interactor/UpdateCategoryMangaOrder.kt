package tachiyomi.domain.category.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.category.repository.CategoryRepository

@Inject
class UpdateCategoryMangaOrder(
    private val categoryRepository: CategoryRepository,
) {

    suspend fun await(categoryId: Long, mangaOrder: List<Long>) {
        categoryRepository.updateMangaOrder(categoryId = categoryId, mangaOrder = mangaOrder)
    }
}
