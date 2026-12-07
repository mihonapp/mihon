package com.ryko.app.data.news

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.paging.PagingSource
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "news_articles",
    indices = [Index(value = ["publishedAt"]), Index(value = ["source"])]
)
data class NewsArticleEntity(
    @PrimaryKey val url: String,
    val title: String,
    val summary: String,
    val source: String,
    val category: String,
    val feedUrl: String,
    val imageUrl: String? = null,
    val publishedAt: Long,
    val publishedLabel: String,
    val fetchedAt: Long
)

@Entity(tableName = "news_feeds")
data class NewsFeedStateEntity(
    @PrimaryKey val feedUrl: String,
    val providerName: String,
    val etag: String? = null,
    val lastModified: String? = null,
    val lastAttemptAt: Long = 0L,
    val lastSuccessAt: Long = 0L,
    val nextRefreshAt: Long = 0L,
    val consecutiveFailures: Int = 0,
    val lastError: String? = null
)

@Dao
interface RykoNewsDao {
    @Query("SELECT * FROM news_articles ORDER BY publishedAt DESC, fetchedAt DESC, url ASC LIMIT :limit")
    fun observeLatest(limit: Int = 200): Flow<List<NewsArticleEntity>>

    @Query("""
        SELECT * FROM news_articles
        WHERE (
            :category = '' OR
            (:category = 'Industry' AND source = 'Anime News Network') OR
            (:category = 'Manhwa' AND category = 'Manga') OR
            category = :category
        )
        AND (
            :query = '' OR
            title LIKE '%' || :query || '%' COLLATE NOCASE OR
            summary LIKE '%' || :query || '%' COLLATE NOCASE OR
            source LIKE '%' || :query || '%' COLLATE NOCASE
        )
        ORDER BY publishedAt DESC, fetchedAt DESC, url ASC
    """)
    fun pagingArticles(category: String, query: String): PagingSource<Int, NewsArticleEntity>

    @Query("""
        SELECT articles.* FROM news_articles AS articles
        INNER JOIN news_bookmarks AS bookmarks ON articles.url = bookmarks.url
        WHERE (
            :category = '' OR
            (:category = 'Industry' AND articles.source = 'Anime News Network') OR
            (:category = 'Manhwa' AND articles.category = 'Manga') OR
            articles.category = :category
        )
        AND (
            :query = '' OR
            articles.title LIKE '%' || :query || '%' COLLATE NOCASE OR
            articles.summary LIKE '%' || :query || '%' COLLATE NOCASE OR
            articles.source LIKE '%' || :query || '%' COLLATE NOCASE
        )
        ORDER BY bookmarks.savedAt DESC, articles.url ASC
    """)
    fun pagingBookmarkedArticles(category: String, query: String): PagingSource<Int, NewsArticleEntity>

    @Query("SELECT articles.* FROM news_articles AS articles INNER JOIN news_bookmarks AS bookmarks ON articles.url = bookmarks.url ORDER BY bookmarks.savedAt DESC")
    fun observeBookmarkedArticles(): Flow<List<NewsArticleEntity>>

    @Query("SELECT * FROM news_articles ORDER BY publishedAt DESC, fetchedAt DESC, url ASC LIMIT :limit OFFSET :offset")
    suspend fun getPage(limit: Int, offset: Int): List<NewsArticleEntity>

    @Upsert
    suspend fun upsertArticles(articles: List<NewsArticleEntity>)

    @Query("SELECT * FROM news_articles WHERE url = :url LIMIT 1")
    suspend fun getArticleByUrl(url: String): NewsArticleEntity?

    @Query("UPDATE news_articles SET imageUrl = :imageUrl WHERE url = :url")
    suspend fun updateArticleImage(url: String, imageUrl: String)

        @Query("SELECT url FROM news_bookmarks ORDER BY savedAt DESC")
    fun observeBookmarks(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveBookmark(bookmark: NewsBookmarkEntity)

    @Query("DELETE FROM news_bookmarks WHERE url = :url")
    suspend fun deleteBookmark(url: String)

    @Query("SELECT * FROM news_feeds WHERE feedUrl = :feedUrl LIMIT 1")
    suspend fun getFeedState(feedUrl: String): NewsFeedStateEntity?

    @Upsert
    suspend fun upsertFeedState(state: NewsFeedStateEntity)

    @Query("DELETE FROM news_articles WHERE url NOT IN (SELECT url FROM news_bookmarks) AND fetchedAt < :cutoff")
    suspend fun deleteOldUnbookmarked(cutoff: Long)

    @Query("SELECT * FROM anilist_cache WHERE cacheKey = :key LIMIT 1")
    suspend fun getAniListCache(key: String): AniListCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveAniListCache(entry: AniListCacheEntity)

    @Query("DELETE FROM anilist_cache WHERE expiresAt <= :now")
    suspend fun deleteExpiredAniListCache(now: Long)

    @Query("DELETE FROM anilist_cache WHERE cacheKey = :key")
    suspend fun deleteAniListCache(key: String)

    @Query("SELECT * FROM media_library ORDER BY savedAt DESC")
    fun observeMediaLibrary(): Flow<List<MediaLibraryEntity>>

    @Query("SELECT * FROM media_library WHERE mediaId = :mediaId LIMIT 1")
    suspend fun getMediaLibraryItem(mediaId: Int): MediaLibraryEntity?

    @Upsert
    suspend fun upsertMediaLibrary(item: MediaLibraryEntity)

    @Query("DELETE FROM media_library WHERE mediaId = :mediaId")
    suspend fun deleteMediaLibraryItem(mediaId: Int)

    @Query("UPDATE media_library SET status = :status WHERE mediaId = :mediaId")
    suspend fun updateMediaLibraryStatus(mediaId: Int, status: String)

    @Query("SELECT * FROM anilist_account_entries WHERE mediaId = :mediaId AND mediaType = :mediaType LIMIT 1")
    suspend fun getAniListAccountEntry(mediaId: Int, mediaType: String): AniListAccountEntryEntity?

    @Query("SELECT * FROM anilist_account_entries ORDER BY mediaType, title COLLATE NOCASE")
    fun observeAniListAccountEntries(): Flow<List<AniListAccountEntryEntity>>

    @Query("DELETE FROM anilist_account_entries WHERE mediaType = :mediaType")
    suspend fun deleteAniListEntriesForType(mediaType: String)

    @Upsert
    suspend fun upsertAniListAccountEntries(entries: List<AniListAccountEntryEntity>)

    @Transaction
    suspend fun replaceAniListEntries(mediaType: String, entries: List<AniListAccountEntryEntity>) {
        deleteAniListEntriesForType(mediaType)
        if (entries.isNotEmpty()) upsertAniListAccountEntries(entries)
    }

    @Query("SELECT COUNT(*) FROM news_articles")
    suspend fun articleCount(): Int
}

@Entity(tableName = "anilist_cache")
data class AniListCacheEntity(
    @PrimaryKey val cacheKey: String,
    val payload: String,
    val cachedAt: Long,
    val expiresAt: Long
)

@Entity(tableName = "news_bookmarks")
data class NewsBookmarkEntity(
    @PrimaryKey val url: String,
    val savedAt: Long
)

@Entity(
    tableName = "media_library",
    indices = [Index(value = ["status"]), Index(value = ["mediaType"])]
)
data class MediaLibraryEntity(
    @PrimaryKey val mediaId: Int,
    val mediaType: String,
    val title: String,
    val cover: String,
    val status: String,
    val isFavourite: Boolean = false,
    val savedAt: Long = System.currentTimeMillis(),
)


@Entity(
    tableName = "anilist_account_entries",
    primaryKeys = ["mediaId", "mediaType"],
    indices = [Index(value = ["status"]), Index(value = ["mediaType"])]
)
data class AniListAccountEntryEntity(
    val mediaId: Int,
    val mediaType: String,
    val entryId: Int,
    val title: String,
    val cover: String,
    val status: String,
    val score: Double,
    val progress: Int,
    val progressVolumes: Int,
    val repeat: Int,
    val priority: Int,
    val notes: String,
    val isPrivate: Boolean,
    val hiddenFromStatusLists: Boolean,
    val customListsJson: String,
    val syncedAt: Long
)

@Database(
    entities = [NewsArticleEntity::class, NewsFeedStateEntity::class, NewsBookmarkEntity::class, AniListCacheEntity::class, MediaLibraryEntity::class, AniListAccountEntryEntity::class],
    version = 5,
    exportSchema = false
)
abstract class RykoNewsDatabase : RoomDatabase() {
    abstract fun newsDao(): RykoNewsDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE news_articles ADD COLUMN imageUrl TEXT")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS anilist_cache (cacheKey TEXT NOT NULL PRIMARY KEY, payload TEXT NOT NULL, cachedAt INTEGER NOT NULL, expiresAt INTEGER NOT NULL)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS media_library (mediaId INTEGER NOT NULL PRIMARY KEY, mediaType TEXT NOT NULL, title TEXT NOT NULL, cover TEXT NOT NULL, status TEXT NOT NULL, isFavourite INTEGER NOT NULL, savedAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_library_status ON media_library(status)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_library_mediaType ON media_library(mediaType)")
            }
        }


        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS anilist_account_entries (
                        mediaId INTEGER NOT NULL,
                        mediaType TEXT NOT NULL,
                        entryId INTEGER NOT NULL,
                        title TEXT NOT NULL,
                        cover TEXT NOT NULL,
                        status TEXT NOT NULL,
                        score REAL NOT NULL,
                        progress INTEGER NOT NULL,
                        progressVolumes INTEGER NOT NULL,
                        repeat INTEGER NOT NULL,
                        priority INTEGER NOT NULL,
                        notes TEXT NOT NULL,
                        isPrivate INTEGER NOT NULL,
                        hiddenFromStatusLists INTEGER NOT NULL,
                        customListsJson TEXT NOT NULL,
                        syncedAt INTEGER NOT NULL,
                        PRIMARY KEY(mediaId, mediaType)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_anilist_account_entries_status ON anilist_account_entries(status)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_anilist_account_entries_mediaType ON anilist_account_entries(mediaType)")
            }
        }

        @Volatile private var INSTANCE: RykoNewsDatabase? = null

        fun get(context: Context): RykoNewsDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RykoNewsDatabase::class.java,
                    "ryko-news.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build().also { INSTANCE = it }
            }
    }
}
