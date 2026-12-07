package tachiyomi.data

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteConcurrencyModel.MultipleReadersSingleWriter
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteConfiguration
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteConnectionFactory
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteDatabaseType
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteDriver
import mihon.data.database.DatabaseRepositoryImpl

internal fun createAndroidxSqlDriver(
    databaseType: AndroidxSqliteDatabaseType,
    walCount: Int,
    databaseRepository: DatabaseRepositoryImpl,
): SqlDriver {
    return AndroidxSqliteDriver(
        connectionFactory = object : AndroidxSqliteConnectionFactory {
            override val driver: SQLiteDriver = BundledSQLiteDriver()

            override fun createConnection(name: String): SQLiteConnection {
                return driver.open(name).apply {
                    execSQL("PRAGMA busy_timeout = 3000")
                }
            }
        },
        databaseType = databaseType,
        schema = Database.Schema,
        configuration = AndroidxSqliteConfiguration(
            isForeignKeyConstraintsEnabled = true,
            concurrencyModel = MultipleReadersSingleWriter(isWal = true, walCount = walCount),
        ),
        // Runs before the driver compares the schema version, and onOpen once the schema is ready
        onConfigure = {
            val version = executePragmaQuery("user_version", { QueryResult.Value(it.apply { next() }.getLong(0)) })
            databaseRepository.isMigrating.value = version in 1..<Database.Schema.version
        },
        onOpen = {
            databaseRepository.isMigrating.value = false
        },
    )
}
