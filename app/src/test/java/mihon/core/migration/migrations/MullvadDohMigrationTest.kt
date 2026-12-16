package mihon.core.migration.migrations

import eu.kanade.tachiyomi.network.NetworkPreferences
import eu.kanade.tachiyomi.network.PREF_DOH_QUAD9
import kotlinx.coroutines.runBlocking
import mihon.core.migration.MigrationContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore

class MullvadDohMigrationTest {

    private val networkPreferences = NetworkPreferences(InMemoryPreferenceStore(), isDebugBuild = false)
    private val migration = MullvadDohMigration(networkPreferences)

    private fun migrate() = runBlocking {
        migration(MigrationContext(dryrun = false, previousVersion = 39))
    }

    @Test
    fun `Mullvad is set back to disabled`() {
        networkPreferences.dohProvider.set(9)

        migrate()

        assertEquals(-1, networkPreferences.dohProvider.get())
        assertFalse(networkPreferences.dohProvider.isSet())
    }

    @Test
    fun `other providers are kept`() {
        networkPreferences.dohProvider.set(PREF_DOH_QUAD9)

        migrate()

        assertEquals(PREF_DOH_QUAD9, networkPreferences.dohProvider.get())
    }
}
