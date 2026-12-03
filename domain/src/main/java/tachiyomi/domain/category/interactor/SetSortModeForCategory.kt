package tachiyomi.domain.category.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.category.repository.CategoryRepository
import tachiyomi.domain.library.model.LibrarySort
import tachiyomi.domain.library.model.plus
import tachiyomi.domain.library.model.sort
import tachiyomi.domain.library.service.LibraryPreferences
import kotlin.random.Random

@Inject
class SetSortModeForCategory(
    private val preferences: LibraryPreferences,
    private val categoryRepository: CategoryRepository,
) {

    suspend fun await(
        categoryId: Long?,
        type: LibrarySort.Type,
        direction: LibrarySort.Direction,
        initialMangaOrders: Map<Long, List<Long>> = emptyMap(),
    ) {
        val category = categoryId?.let { categoryRepository.get(it) }
        val flags = (category?.flags ?: 0) + type + direction
        if (type == LibrarySort.Type.Random) {
            preferences.randomSortSeed.set(Random.nextInt())
        }
        if (category != null && preferences.categorizedDisplaySettings.get()) {
            if (type == LibrarySort.Type.DragAndDrop && category.sort.type != LibrarySort.Type.DragAndDrop) {
                initialMangaOrders[category.id]?.let { order ->
                    categoryRepository.updateMangaOrder(categoryId = category.id, mangaOrder = order)
                }
            }
            categoryRepository.updateFlags(categoryId = category.id, flags = flags)
        } else {
            if (type == LibrarySort.Type.DragAndDrop) {
                val nonDragCategoryIds = categoryRepository.getAll()
                    .filter { it.sort.type != LibrarySort.Type.DragAndDrop }
                    .map { it.id }
                val ordersToSave = initialMangaOrders.filterKeys { it in nonDragCategoryIds }
                categoryRepository.updateMangaOrders(ordersToSave)
            }
            preferences.sortingMode.set(LibrarySort(type, direction))
            categoryRepository.updateAllFlags(flags)
        }
    }

    suspend fun await(
        category: Category?,
        type: LibrarySort.Type,
        direction: LibrarySort.Direction,
        initialMangaOrders: Map<Long, List<Long>> = emptyMap(),
    ) {
        await(category?.id, type, direction, initialMangaOrders)
    }
}
