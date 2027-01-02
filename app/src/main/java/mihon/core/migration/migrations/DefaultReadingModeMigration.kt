package mihon.core.migration.migrations

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext

@Inject
@ContributesIntoSet(AppScope::class)
class DefaultReadingModeMigration(
    private val readerPreferences: ReaderPreferences,
) : Migration {
    override val version: Float = 43f

    override suspend fun invoke(migrationContext: MigrationContext): Boolean {
        val defaultReadingMode = readerPreferences.defaultReadingMode
        if (!defaultReadingMode.isSet()) {
            defaultReadingMode.set(ReadingMode.RIGHT_TO_LEFT.flagValue)
        }
        return true
    }
}
