package mihon.core.migration.migrations

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.track.Tracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.data.track.anilist.Anilist
import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext
import mihon.domain.auth.model.Auth
import mihon.domain.auth.model.AuthSession
import mihon.domain.auth.service.AuthPreferences
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

@Inject
@ContributesIntoSet(AppScope::class)
class TrackerAuthSessionMigration(
    private val preferenceStore: PreferenceStore,
    private val authPreferences: AuthPreferences,
    private val trackerManager: TrackerManager,
) : Migration {
    override val version: Float = 40f

    override suspend fun invoke(migrationContext: MigrationContext): Boolean {
        trackerManager.trackers.filter { it is Auth }.forEach { tracker ->
            val username = username(tracker)
            val password = password(tracker)
            val authExpired = authExpired(tracker)

            val session = authPreferences.session(tracker.id)
            if (!session.isSet() && username.get().isNotEmpty() && password.get().isNotEmpty()) {
                session.set(AuthSession(credentials = getCredentials(tracker), authExpired = authExpired.get()))
            }

            listOf(username, password, token(tracker), authExpired).forEach { it.delete() }
        }
        return true
    }

    private fun getCredentials(tracker: Tracker): String = when (tracker) {
        is Anilist -> password(tracker).get()
        else -> throw IllegalStateException("No auth session migration for ${tracker.name}")
    }

    private fun username(tracker: Tracker) =
        preferenceStore.getString(Preference.privateKey("pref_mangasync_username_${tracker.id}"))

    private fun password(tracker: Tracker) =
        preferenceStore.getString(Preference.privateKey("pref_mangasync_password_${tracker.id}"))

    private fun token(tracker: Tracker) =
        preferenceStore.getString(Preference.privateKey("track_token_${tracker.id}"))

    private fun authExpired(tracker: Tracker) =
        preferenceStore.getBoolean(Preference.privateKey("pref_tracker_auth_expired_${tracker.id}"))
}
