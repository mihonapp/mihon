package android.app

import android.content.Context
import android.content.SharedPreferences
import android.content.StoreBackedSharedPreferences
import eu.kanade.tachiyomi.data.backup.SourcePreferenceStore
import java.io.File
import java.util.concurrent.ConcurrentHashMap

abstract class Application : Context()

class ShimApplication(
    private val sourcePreferenceStore: SourcePreferenceStore,
    override val cacheDir: File,
) : Application() {

    private val sharedPreferencesCache = ConcurrentHashMap<String, SharedPreferences>()

    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        return sharedPreferencesCache.computeIfAbsent(name) {
            StoreBackedSharedPreferences(name = name, store = sourcePreferenceStore)
        }
    }
}
