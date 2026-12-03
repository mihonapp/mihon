package eu.kanade.tachiyomi.data.backup.restore.restorers

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.backup.models.BackupCategory
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.model.NewCategory
import tachiyomi.domain.category.repository.CategoryRepository
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetFavorites

@Inject
class CategoriesRestorer(
    private val categoryRepository: CategoryRepository,
    private val getCategories: GetCategories,
    private val getFavorites: GetFavorites,
    private val libraryPreferences: LibraryPreferences,
) {

    suspend operator fun invoke(backupCategories: List<BackupCategory>) {
        if (backupCategories.isEmpty()) return

        val dbCategories = getCategories.await()
        val dbCategoryNames = dbCategories.mapTo(HashSet()) { it.name }

        val newCategories = backupCategories
            .filter { it.name !in dbCategoryNames }
            .sortedBy { it.order }
        categoryRepository.insertAll(newCategories.map { NewCategory(name = it.name, flags = it.flags) })

        val flags = buildSet {
            dbCategories.mapTo(this) { it.flags }
            newCategories.mapTo(this) { it.flags }
        }
        libraryPreferences.categorizedDisplaySettings.set(flags.size > 1)
    }

    /**
     * Restores each category's manual manga order, once the manga it refers to are restored.
     */
    suspend fun restoreMangaOrder(backupCategories: List<BackupCategory>) {
        val backupOrders = backupCategories.filter { it.mangaOrder.isNotEmpty() }
        if (backupOrders.isEmpty()) return

        val dbCategoriesByName = getCategories.await().associateBy { it.name }
        val mangaIdsByRef = getFavorites.await().associate { (it.source to it.url) to it.id }

        backupOrders.forEach { backupCategory ->
            val category = dbCategoriesByName[backupCategory.name] ?: return@forEach
            // Like a category's sort, an order already on this device is kept
            if (category.mangaOrder.isNotEmpty()) return@forEach

            val mangaOrder = backupCategory.mangaOrder.mapNotNull { mangaIdsByRef[it.source to it.url] }
            categoryRepository.updateMangaOrder(categoryId = category.id, mangaOrder = mangaOrder)
        }
    }
}
