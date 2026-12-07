package tachiyomi.core.common.preference

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class JvmPreferenceStore(
    private val file: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : PreferenceStore {

    private val lock = ReentrantLock()
    private val json = Json { ignoreUnknownKeys = true }
    private val entries: MutableMap<String, StoredValue> = loadInitial().toMutableMap()
    private val stateFlow = MutableStateFlow(entries.toMap())

    override fun getString(key: String, defaultValue: String): Preference<String> =
        JvmPreference(
            key = key,
            defaultValue = defaultValue,
            read = { (it as? StoredValue.Str)?.value ?: defaultValue },
            encode = { StoredValue.Str(it) },
        )

    override fun getLong(key: String, defaultValue: Long): Preference<Long> =
        JvmPreference(
            key = key,
            defaultValue = defaultValue,
            read = { (it as? StoredValue.Lng)?.value ?: defaultValue },
            encode = { StoredValue.Lng(it) },
        )

    override fun getInt(key: String, defaultValue: Int): Preference<Int> =
        JvmPreference(
            key = key,
            defaultValue = defaultValue,
            read = { (it as? StoredValue.Num)?.value ?: defaultValue },
            encode = { StoredValue.Num(it) },
        )

    override fun getFloat(key: String, defaultValue: Float): Preference<Float> =
        JvmPreference(
            key = key,
            defaultValue = defaultValue,
            read = { (it as? StoredValue.Flt)?.value ?: defaultValue },
            encode = { StoredValue.Flt(it) },
        )

    override fun getBoolean(key: String, defaultValue: Boolean): Preference<Boolean> =
        JvmPreference(
            key = key,
            defaultValue = defaultValue,
            read = { (it as? StoredValue.Bool)?.value ?: defaultValue },
            encode = { StoredValue.Bool(it) },
        )

    override fun getStringSet(key: String, defaultValue: Set<String>): Preference<Set<String>> =
        JvmPreference(
            key = key,
            defaultValue = defaultValue,
            read = { (it as? StoredValue.StrSet)?.value ?: defaultValue },
            encode = { StoredValue.StrSet(it) },
        )

    override fun <T> getObjectFromString(
        key: String,
        defaultValue: T,
        serializer: (T) -> String,
        deserializer: (String) -> T,
    ): Preference<T> = JvmPreference(
        key = key,
        defaultValue = defaultValue,
        read = { stored ->
            val raw = (stored as? StoredValue.Str)?.value ?: return@JvmPreference defaultValue
            try {
                deserializer(raw)
            } catch (_: Exception) {
                defaultValue
            }
        },
        encode = { StoredValue.Str(serializer(it)) },
    )

    override fun <T> getObjectFromInt(
        key: String,
        defaultValue: T,
        serializer: (T) -> Int,
        deserializer: (Int) -> T,
    ): Preference<T> = JvmPreference(
        key = key,
        defaultValue = defaultValue,
        read = { stored ->
            val raw = (stored as? StoredValue.Num)?.value ?: return@JvmPreference defaultValue
            try {
                deserializer(raw)
            } catch (_: Exception) {
                defaultValue
            }
        },
        encode = { StoredValue.Num(serializer(it)) },
    )

    override fun <T> getObjectSetFromStringSet(
        key: String,
        defaultValue: Set<T>,
        serializer: (T) -> String,
        deserializer: (String) -> T?,
    ): Preference<Set<T>> = JvmPreference(
        key = key,
        defaultValue = defaultValue,
        read = { stored ->
            val raw = (stored as? StoredValue.StrSet)?.value ?: return@JvmPreference defaultValue
            try {
                raw.mapNotNull(deserializer).toSet()
            } catch (_: Exception) {
                defaultValue
            }
        },
        encode = { StoredValue.StrSet(it.map(serializer).toSet()) },
    )

    override fun getAll(): Map<String, *> = stateFlow.value.mapValues { (_, v) -> v.unwrap() }

    private fun update(key: String, value: StoredValue?) {
        lock.withLock {
            if (value == null) {
                entries.remove(key)
            } else {
                entries[key] = value
            }
            val snapshot = entries.toMap()
            persistLocked(snapshot)
            stateFlow.value = snapshot
        }
    }

    private fun loadInitial(): Map<String, StoredValue> {
        if (!fileSystem.exists(file)) return emptyMap()
        val content = fileSystem.read(file) { readUtf8() }
        if (content.isBlank()) return emptyMap()
        return json.decodeFromString(content)
    }

    private fun persistLocked(snapshot: Map<String, StoredValue>) {
        file.parent?.let { fileSystem.createDirectories(it) }
        val tmpName = "${file.name}.${UUID.randomUUID()}.tmp"
        val tmpPath = file.parent?.div(tmpName) ?: tmpName.toPath()
        try {
            fileSystem.write(tmpPath) {
                writeUtf8(json.encodeToString(snapshot))
            }
            fileSystem.atomicMove(tmpPath, file)
        } catch (e: Throwable) {
            try {
                fileSystem.delete(tmpPath)
            } catch (_: Throwable) {
                // Best-effort cleanup of temp file
            }
            throw e
        }
    }

    private inner class JvmPreference<T>(
        private val key: String,
        private val defaultValue: T,
        private val read: (StoredValue?) -> T,
        private val encode: (T) -> StoredValue,
    ) : Preference<T> {

        override fun key(): String = key

        override fun get(): T = read(stateFlow.value[key])

        override fun set(value: T) {
            update(key, encode(value))
        }

        override fun isSet(): Boolean = stateFlow.value.containsKey(key)

        override fun delete() {
            update(key, null)
        }

        override fun defaultValue(): T = defaultValue

        override fun changes(): Flow<T> = stateFlow
            .map { read(it[key]) }
            .distinctUntilChanged()

        override fun stateIn(scope: CoroutineScope): StateFlow<T> =
            changes().stateIn(scope, SharingStarted.Eagerly, get())
    }

    @Serializable
    private sealed interface StoredValue {
        fun unwrap(): Any

        @Serializable
        @SerialName("string")
        data class Str(val value: String) : StoredValue {
            override fun unwrap(): Any = value
        }

        @Serializable
        @SerialName("long")
        data class Lng(val value: Long) : StoredValue {
            override fun unwrap(): Any = value
        }

        @Serializable
        @SerialName("int")
        data class Num(val value: Int) : StoredValue {
            override fun unwrap(): Any = value
        }

        @Serializable
        @SerialName("float")
        data class Flt(val value: Float) : StoredValue {
            override fun unwrap(): Any = value
        }

        @Serializable
        @SerialName("boolean")
        data class Bool(val value: Boolean) : StoredValue {
            override fun unwrap(): Any = value
        }

        @Serializable
        @SerialName("string_set")
        data class StrSet(val value: Set<String>) : StoredValue {
            override fun unwrap(): Any = value
        }
    }
}
