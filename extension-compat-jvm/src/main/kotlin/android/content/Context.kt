package android.content

import java.io.File

abstract class Context {

    abstract val cacheDir: File

    open val filesDir: File
        get() = cacheDir

    open val applicationContext: Context
        get() = this

    open val packageName: String
        get() = "eu.kanade.tachiyomi"

    abstract fun getSharedPreferences(name: String, mode: Int): SharedPreferences

    open fun getExternalCacheDir(): File? = cacheDir

    companion object {
        const val MODE_PRIVATE: Int = 0
    }
}
