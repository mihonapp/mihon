package android.content

import eu.kanade.tachiyomi.data.backup.SourcePreferenceStore
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

interface SharedPreferences {

    fun getAll(): Map<String, *>

    fun getString(key: String, defValue: String?): String?

    fun getStringSet(key: String, defValues: Set<String>?): Set<String>?

    fun getInt(key: String, defValue: Int): Int

    fun getLong(key: String, defValue: Long): Long

    fun getFloat(key: String, defValue: Float): Float

    fun getBoolean(key: String, defValue: Boolean): Boolean

    fun contains(key: String): Boolean

    fun edit(): Editor

    fun registerOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener)

    fun unregisterOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener)

    fun interface OnSharedPreferenceChangeListener {
        fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?)
    }

    interface Editor {
        fun putString(key: String, value: String?): Editor
        fun putStringSet(key: String, values: Set<String>?): Editor
        fun putInt(key: String, value: Int): Editor
        fun putLong(key: String, value: Long): Editor
        fun putFloat(key: String, value: Float): Editor
        fun putBoolean(key: String, value: Boolean): Editor
        fun remove(key: String): Editor
        fun clear(): Editor
        fun commit(): Boolean
        fun apply()
    }
}

internal class StoreBackedSharedPreferences(
    private val name: String,
    private val store: SourcePreferenceStore,
) : SharedPreferences {

    private val lock = ReentrantLock()
    private val values: MutableMap<String, Any?> = store.getPreferences(name).toMutableMap()
    private val listeners = CopyOnWriteArraySet<SharedPreferences.OnSharedPreferenceChangeListener>()

    override fun getAll(): Map<String, *> = lock.withLock {
        values.toMap()
    }

    override fun getString(key: String, defValue: String?): String? = lock.withLock {
        values[key] as? String ?: defValue
    }

    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? = lock.withLock {
        (values[key] as? Set<String>)?.toSet() ?: defValues
    }

    override fun getInt(key: String, defValue: Int): Int = lock.withLock {
        (values[key] as? Number)?.toInt() ?: defValue
    }

    override fun getLong(key: String, defValue: Long): Long = lock.withLock {
        (values[key] as? Number)?.toLong() ?: defValue
    }

    override fun getFloat(key: String, defValue: Float): Float = lock.withLock {
        (values[key] as? Number)?.toFloat() ?: defValue
    }

    override fun getBoolean(key: String, defValue: Boolean): Boolean = lock.withLock {
        values[key] as? Boolean ?: defValue
    }

    override fun contains(key: String): Boolean = lock.withLock {
        values.containsKey(key)
    }

    override fun edit(): SharedPreferences.Editor = EditorImpl()

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener,
    ) {
        listeners.add(listener)
    }

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener,
    ) {
        listeners.remove(listener)
    }

    private inner class EditorImpl : SharedPreferences.Editor {
        private val pending = LinkedHashMap<String, Any?>()
        private var clearRequested = false

        override fun putString(key: String, value: String?): SharedPreferences.Editor = apply {
            pending[key] = value
        }

        override fun putStringSet(key: String, values: Set<String>?): SharedPreferences.Editor = apply {
            pending[key] = values?.toSet()
        }

        override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply {
            pending[key] = value
        }

        override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply {
            pending[key] = value
        }

        override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply {
            pending[key] = value
        }

        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply {
            pending[key] = value
        }

        override fun remove(key: String): SharedPreferences.Editor = apply {
            pending[key] = REMOVE_SENTINEL
        }

        override fun clear(): SharedPreferences.Editor = apply {
            clearRequested = true
        }

        override fun commit(): Boolean {
            val changedKeys = mutableListOf<String>()
            val toPersist = LinkedHashMap<String, Any?>()

            lock.withLock {
                if (clearRequested) {
                    changedKeys.addAll(values.keys)
                    values.clear()
                }
                for ((key, value) in pending) {
                    if (value === REMOVE_SENTINEL || value == null) {
                        if (values.remove(key) != null) {
                            changedKeys.add(key)
                        }
                    } else {
                        val previous = values.put(key, value)
                        if (previous != value) {
                            changedKeys.add(key)
                        }
                        toPersist[key] = value
                    }
                }
                if (toPersist.isNotEmpty()) {
                    store.putPreferences(name, toPersist)
                }
            }

            changedKeys.distinct().forEach { key ->
                listeners.forEach { listener ->
                    listener.onSharedPreferenceChanged(this@StoreBackedSharedPreferences, key)
                }
            }
            return true
        }

        override fun apply() {
            commit()
        }
    }

    private companion object {
        val REMOVE_SENTINEL = Any()
    }
}
