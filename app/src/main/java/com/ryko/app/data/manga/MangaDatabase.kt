package com.ryko.app.data.manga

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        MangaEntity::class,
        ChapterEntity::class,
        MangaHistoryEntity::class,
        MangaCategoryEntity::class,
        MangaCategoryCrossRef::class,
        MangaExtensionRepositoryEntity::class,
        MangaSourceEntity::class,
        AniListMangaSourceMappingEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MangaDatabase : RoomDatabase() {
    abstract fun mangaDao(): MangaDao

    companion object {
        @Volatile
        private var instance: MangaDatabase? = null

        fun get(context: Context): MangaDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MangaDatabase::class.java,
                    "ryko-manga.db"
                ).build().also { instance = it }
            }
    }
}
