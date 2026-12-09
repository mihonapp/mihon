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
        AniListMangaSourceMappingEntity::class,
        MangaExtensionCatalogEntryEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class MangaDatabase : RoomDatabase() {
    abstract fun mangaDao(): MangaDao

    companion object {
        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE manga_extension_repositories ADD COLUMN website TEXT")
                db.execSQL("ALTER TABLE manga_extension_repositories ADD COLUMN shortName TEXT")
                db.execSQL("ALTER TABLE manga_extension_repositories ADD COLUMN indexUrl TEXT")
                db.execSQL("ALTER TABLE manga_extension_repositories ADD COLUMN pendingSigningKeyFingerprint TEXT")
                db.execSQL("ALTER TABLE manga_extension_repositories ADD COLUMN isTrusted INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE manga_sources ADD COLUMN repositoryId TEXT")
            }
        }

        private val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS manga_extension_catalog_entries (repositoryId TEXT NOT NULL, packageName TEXT NOT NULL, name TEXT NOT NULL, extensionLib TEXT NOT NULL, versionName TEXT NOT NULL, versionCode INTEGER NOT NULL, apkUrl TEXT NOT NULL, explicitlySafe INTEGER NOT NULL, refreshedAt INTEGER NOT NULL, PRIMARY KEY(repositoryId, packageName))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_manga_extension_catalog_entries_packageName ON manga_extension_catalog_entries(packageName)")
            }
        }

        @Volatile
        private var instance: MangaDatabase? = null

        fun get(context: Context): MangaDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MangaDatabase::class.java,
                    "ryko-manga.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { instance = it }
            }
    }
}
