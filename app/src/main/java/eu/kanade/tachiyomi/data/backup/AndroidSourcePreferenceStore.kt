package eu.kanade.tachiyomi.data.backup

import androidx.core.content.edit
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.preferenceKey
import eu.kanade.tachiyomi.source.sourcePreferences
import kotlinx.coroutines.runBlocking
import tachiyomi.domain.source.service.SourceManager

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class AndroidSourcePreferenceStore(
    private val sourceManager: SourceManager,
) : SourcePreferenceStore {

    override fun listSourceKeys(): List<String> = runBlocking {
        sourceManager.getAll()
            .filterIsInstance<ConfigurableSource>()
            .map { it.preferenceKey() }
    }

    override fun getPreferences(sourceKey: String): Map<String, Any?> {
        return sourcePreferences(sourceKey).all
    }

    @Suppress("UNCHECKED_CAST")
    override fun putPreferences(sourceKey: String, values: Map<String, Any?>) {
        if (values.isEmpty()) return
        sourcePreferences(sourceKey).edit {
            values.forEach { (key, value) ->
                when (value) {
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is String -> putString(key, value)
                    is Boolean -> putBoolean(key, value)
                    is Set<*> -> (value as? Set<String>)?.let { putStringSet(key, it) }
                    null -> remove(key)
                }
            }
        }
    }
}
