package com.ryko.app.data.manga

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "mangas",
    indices = [Index(value = ["sourceId", "sourceUrl"], unique = true), Index(value = ["title"])]
)
data class MangaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: String,
    val sourceUrl: String,
    val title: String,
    val alternateTitles: String = "",
    val author: String? = null,
    val artist: String? = null,
    val description: String = "",
    val coverUrl: String? = null,
    val genres: String = "",
    val status: String = "UNKNOWN",
    val initialized: Boolean = false,
    val inLibrary: Boolean = false,
    val isFavourite: Boolean = false,
    val lastUpdatedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "chapters",
    foreignKeys = [ForeignKey(
        entity = MangaEntity::class,
        parentColumns = ["id"],
        childColumns = ["mangaId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["mangaId", "sourceUrl"], unique = true), Index(value = ["mangaId", "sourceOrder"])]
)
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mangaId: Long,
    val sourceUrl: String,
    val name: String,
    val chapterNumber: Float? = null,
    val scanlator: String? = null,
    val uploadDate: Long = 0L,
    val sourceOrder: Int = 0,
    val isRead: Boolean = false,
    val isBookmarked: Boolean = false,
    val lastPageRead: Int = 0,
    val pageCount: Int = 0,
    val readAt: Long? = null
)

@Entity(
    tableName = "manga_history",
    foreignKeys = [ForeignKey(
        entity = MangaEntity::class,
        parentColumns = ["id"],
        childColumns = ["mangaId"],
        onDelete = ForeignKey.CASCADE
    ), ForeignKey(
        entity = ChapterEntity::class,
        parentColumns = ["id"],
        childColumns = ["chapterId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["mangaId", "readAt"]), Index(value = ["chapterId"], unique = true)]
)
data class MangaHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mangaId: Long,
    val chapterId: Long,
    val lastPageRead: Int = 0,
    val readAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "manga_categories", indices = [Index(value = ["name"], unique = true)])
data class MangaCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val order: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "manga_category_cross_ref",
    primaryKeys = ["mangaId", "categoryId"],
    foreignKeys = [ForeignKey(entity = MangaEntity::class, parentColumns = ["id"], childColumns = ["mangaId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = MangaCategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("categoryId")]
)
data class MangaCategoryCrossRef(val mangaId: Long, val categoryId: Long)

@Entity(tableName = "manga_extension_repositories", indices = [Index(value = ["url"], unique = true)])
data class MangaExtensionRepositoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val signingKeyFingerprint: String? = null,
    val enabled: Boolean = true,
    val lastRefreshAt: Long = 0L,
    val lastError: String? = null,
    val website: String? = null,
    val shortName: String? = null,
    val indexUrl: String? = null,
    val pendingSigningKeyFingerprint: String? = null,
    val isTrusted: Boolean = false
)

@Entity(tableName = "manga_sources", indices = [Index(value = ["packageName", "sourceKey"], unique = true)])
data class MangaSourceEntity(
    @PrimaryKey val id: String,
    val packageName: String,
    val repositoryId: String? = null,
    val sourceKey: String,
    val name: String,
    val language: String,
    val versionName: String,
    val isInstalled: Boolean = false,
    val isEnabled: Boolean = true,
    val isNsfw: Boolean = false,
    val updatedAt: Long = 0L
)

@Entity(
    tableName = "anilist_manga_source_mapping",
    indices = [Index(value = ["anilistMediaId"], unique = true), Index(value = ["mangaId"])]
)
data class AniListMangaSourceMappingEntity(
    @PrimaryKey val anilistMediaId: Int,
    val mangaId: Long,
    val matchMethod: String = "MANUAL",
    val confidence: Float = 1f,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "manga_extension_catalog_entries",
    primaryKeys = ["repositoryId", "packageName"],
    indices = [Index(value = ["packageName"])]
)
data class MangaExtensionCatalogEntryEntity(
    val repositoryId: String,
    val packageName: String,
    val name: String,
    val extensionLib: String,
    val versionName: String,
    val versionCode: Long,
    val apkUrl: String,
    val explicitlySafe: Boolean,
    val refreshedAt: Long = System.currentTimeMillis()
)
