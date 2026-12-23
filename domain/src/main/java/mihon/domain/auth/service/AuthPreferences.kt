package mihon.domain.auth.service

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json
import mihon.domain.auth.model.AuthSession
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

@Inject
@SingleIn(AppScope::class)
class AuthPreferences(
    private val preferenceStore: PreferenceStore,
    private val json: Json,
) {

    fun session(id: Long): Preference<AuthSession?> = preferenceStore.getObjectFromString(
        key = Preference.privateKey("pref_auth_session_$id"),
        defaultValue = null,
        serializer = { json.encodeToString(it) },
        deserializer = { json.decodeFromString(it) },
    )

    fun oAuthState(id: Long): Preference<String> = preferenceStore.getString(
        Preference.appStateKey("pref_oauth_state_$id"),
        "",
    )
}
