package eu.kanade.tachiyomi.data.backup.create.creators

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.backup.models.BackupCategory
import eu.kanade.tachiyomi.data.backup.models.toBackupCategory
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.manga.interactor.GetFavorites

@Inject
class CategoriesBackupCreator(
    private val getCategories: GetCategories,
    private val getFavorites: GetFavorites,
) {

    suspend operator fun invoke(): List<BackupCategory> {
        val categories = getCategories.await().filterNot(Category::isSystemCategory)
        val mangaById = if (categories.any { it.mangaOrder.isNotEmpty() }) {
            getFavorites.await().associateBy { it.id }
        } else {
            emptyMap()
        }
        return categories.map { it.toBackupCategory(mangaById) }
    }
}
