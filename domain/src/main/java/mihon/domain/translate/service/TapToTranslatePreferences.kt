package mihon.domain.translate.service

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import mihon.domain.translate.model.TapToTranslateDefault
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum

@Inject
@SingleIn(AppScope::class)
class TapToTranslatePreferences(
    preferenceStore: PreferenceStore,
) {

    val enabledByDefault: Preference<TapToTranslateDefault> = preferenceStore.getEnum(
        "tap_to_translate_default",
        TapToTranslateDefault.None,
    )

    val categories: Preference<Set<String>> = preferenceStore.getStringSet(CATEGORIES_PREF_KEY, emptySet())

    val showInLibrary: Preference<Boolean> = preferenceStore.getBoolean("tap_to_translate_show_in_library", false)

    companion object {
        private const val CATEGORIES_PREF_KEY = "tap_to_translate_categories"
        val categoryPreferenceKeys = setOf(CATEGORIES_PREF_KEY)
    }
}
