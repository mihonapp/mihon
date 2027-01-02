package mihon.core.migration.migrations

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.network.NetworkPreferences
import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext

/**
 * Turns DNS over HTTPS off for users who picked Mullvad, which shut down its DoH service.
 */
@Inject
@ContributesIntoSet(AppScope::class)
class MullvadDohMigration(
    private val networkPreferences: NetworkPreferences,
) : Migration {
    override val version: Float = 40f

    override suspend fun invoke(migrationContext: MigrationContext): Boolean {
        val dohProvider = networkPreferences.dohProvider
        if (dohProvider.get() == MULLVAD) {
            dohProvider.delete()
        }
        return true
    }

    companion object {
        private const val MULLVAD = 9
    }
}
