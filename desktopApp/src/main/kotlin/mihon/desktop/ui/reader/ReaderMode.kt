package mihon.desktop.ui.reader

import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

const val DESKTOP_READER_MODE_KEY = "desktop_reader_mode"

enum class ReaderMode(val label: String) {
    PagedLtr("Paginado (LTR)"),
    PagedRtl("Paginado (RTL)"),
    Webtoon("Webtoon"),
    ;

    companion object {
        fun fromName(name: String): ReaderMode {
            return entries.firstOrNull { it.name == name } ?: PagedRtl
        }

        fun preference(preferenceStore: PreferenceStore): Preference<String> {
            return preferenceStore.getString(DESKTOP_READER_MODE_KEY, PagedRtl.name)
        }
    }
}
