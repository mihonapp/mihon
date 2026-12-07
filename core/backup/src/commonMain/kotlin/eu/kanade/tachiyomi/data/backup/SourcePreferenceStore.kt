package eu.kanade.tachiyomi.data.backup

interface SourcePreferenceStore {
    fun listSourceKeys(): List<String>
    fun getPreferences(sourceKey: String): Map<String, Any?>
    fun putPreferences(sourceKey: String, values: Map<String, Any?>)
}
