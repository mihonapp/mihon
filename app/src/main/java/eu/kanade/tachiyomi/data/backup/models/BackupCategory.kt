package eu.kanade.tachiyomi.data.backup.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.manga.model.Manga

@Serializable
class BackupCategory(
    @ProtoNumber(1) var name: String,
    @ProtoNumber(2) var order: Long = 0,
    @ProtoNumber(3) var id: Long = 0,
    // @ProtoNumber(3) val updateInterval: Int = 0, 1.x value not used in 0.x
    @ProtoNumber(100) var flags: Long = 0,
    @ProtoNumber(101) var mangaOrder: List<BackupMangaRef> = emptyList(),
)

/**
 * A manga identified by source and URL, as its id differs on the restoring device.
 */
@Serializable
class BackupMangaRef(
    @ProtoNumber(1) var source: Long,
    @ProtoNumber(2) var url: String,
)

fun Category.toBackupCategory(mangaById: Map<Long, Manga>): BackupCategory {
    return BackupCategory(
        id = id,
        name = name,
        order = order,
        flags = flags,
        mangaOrder = mangaOrder.mapNotNull { mangaId ->
            mangaById[mangaId]?.let { BackupMangaRef(source = it.source, url = it.url) }
        },
    )
}
