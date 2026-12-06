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
import androidx.room.RoomDatabase
import androidx.room.Upsert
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
    @Query("SELECT * FROM news_articles ORDER BY publishedAt DESC, fetchedAt DESC LIMIT :limit")
    fun observeLatest(limit: Int = 200): Flow<List<NewsArticleEntity>>

    @Query("SELECT articles.* FROM news_articles AS articles INNER JOIN news_bookmarks AS bookmarks ON articles.url = bookmarks.url ORDER BY bookmarks.savedAt DESC")
    fun observeBookmarkedArticles(): Flow<List<NewsArticleEntity>>

    @Query("SELECT * FROM news_articles ORDER BY publishedAt DESC, fetchedAt DESC LIMIT :limit OFFSET :offset")
    suspend fun getPage(limit: Int, offset: Int): List<NewsArticleEntity>

    @Upsert
    suspend fun upsertArticles(articles: List<NewsArticleEntity>)

    @Query("UPDATE news_articles SET fetchedAt = fetchedAt WHERE url = :url")
    suspend fun touchArticle(url: String)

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

    @Query("DELETE FROM news_articles WHERE isBookmarked = 0 AND fetchedAt < :cutoff")
    suspend fun deleteOldUnbookmarked(cutoff: Long)

    @Query("SELECT COUNT(*) FROM news_articles")
    suspend fun articleCount(): Int
}

@Entity(tableName = "news_bookmarks")
data class NewsBookmarkEntity(
    @PrimaryKey val url: String,
    val savedAt: Long
)

@Database(
    entities = [NewsArticleEntity::class, NewsFeedStateEntity::class, NewsBookmarkEntity::class],
    version = 1,
    exportSchema = false
)
abstract class RykoNewsDatabase : RoomDatabase() {
    abstract fun newsDao(): RykoNewsDao

    companion object {
        @Volatile private var INSTANCE: RykoNewsDatabase? = null

        fun get(context: Context): RykoNewsDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RykoNewsDatabase::class.java,
                    "ryko-news.db"
                ).build().also { INSTANCE = it }
            }
    }
}
