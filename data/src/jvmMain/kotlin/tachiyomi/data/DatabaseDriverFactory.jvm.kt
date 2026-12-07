package tachiyomi.data

import app.cash.sqldelight.db.SqlDriver
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteDatabaseType
import mihon.data.database.DatabaseRepositoryImpl

fun createJvmSqlDriver(
    dbPath: String,
    databaseRepository: DatabaseRepositoryImpl,
): SqlDriver {
    return createAndroidxSqlDriver(
        databaseType = AndroidxSqliteDatabaseType.File(dbPath),
        walCount = 4,
        databaseRepository = databaseRepository,
    )
}
