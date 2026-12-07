package eu.kanade.tachiyomi.data.backup

import okio.FileSystem
import okio.Path
import tachiyomi.core.common.preference.JvmPreferenceStore
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

class JvmSourcePreferenceStore(
    private val directory: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : SourcePreferenceStore {

    private val stores = ConcurrentHashMap<String, JvmPreferenceStore>()

    override fun listSourceKeys(): List<String> {
        if (!fileSystem.exists(directory)) return emptyList()
        return fileSystem.list(directory)
            .mapNotNull { path ->
                val name = path.name
                if (name.endsWith(FILE_EXTENSION) && fileSystem.metadataOrNull(path)?.isRegularFile == true) {
                    decodeSourceKey(name.removeSuffix(FILE_EXTENSION))
                } else {
                    null
                }
            }
            .sorted()
    }

    override fun getPreferences(sourceKey: String): Map<String, Any?> {
        val file = fileFor(sourceKey)
        if (!fileSystem.exists(file) && !stores.containsKey(sourceKey)) {
            return emptyMap()
        }
        return storeFor(sourceKey).getAll()
    }

    @Suppress("UNCHECKED_CAST")
    override fun putPreferences(sourceKey: String, values: Map<String, Any?>) {
        if (values.isEmpty()) return
        val store = storeFor(sourceKey)
        values.forEach { (key, value) ->
            when (value) {
                is Int -> store.getInt(key).set(value)
                is Long -> store.getLong(key).set(value)
                is Float -> store.getFloat(key).set(value)
                is String -> store.getString(key).set(value)
                is Boolean -> store.getBoolean(key).set(value)
                is Set<*> -> (value as? Set<String>)?.let { store.getStringSet(key).set(it) }
                null -> Unit
            }
        }
    }

    private fun storeFor(sourceKey: String): JvmPreferenceStore {
        return stores.computeIfAbsent(sourceKey) {
            JvmPreferenceStore(file = fileFor(sourceKey), fileSystem = fileSystem)
        }
    }

    private fun fileFor(sourceKey: String): Path {
        return directory / "${encodeSourceKey(sourceKey)}$FILE_EXTENSION"
    }

    private fun encodeSourceKey(sourceKey: String): String {
        return URLEncoder.encode(sourceKey, StandardCharsets.UTF_8)
            .replace("*", "%2A")
    }

    private fun decodeSourceKey(encoded: String): String {
        return URLDecoder.decode(encoded, StandardCharsets.UTF_8)
    }

    private companion object {
        const val FILE_EXTENSION = ".json"
    }
}
