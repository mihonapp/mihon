package mihon.desktop

import java.io.File

/**
 * Resolves OS-native data and cache directories for Kybio Desktop, with an injectable
 * constructor for isolated tests.
 */
class DesktopPaths(
    val dataDir: File,
    val cacheDir: File,
) {

    val storageDir: File = File(dataDir, "storage")
    val extensionsDir: File = File(dataDir, "extensions")
    val prefsDir: File = File(dataDir, "prefs")
    val sourcePrefsDir: File = File(prefsDir, "sources")
    val dbDir: File = File(dataDir, "db")

    val appPrefsFile: File = File(prefsDir, "kybio_prefs.json")
    val databaseFile: File = File(dbDir, "tachiyomi.db")
    val httpCacheDir: File = File(cacheDir, "http")
    val cookiesFile: File = File(cacheDir, "cookies.json")

    fun ensureDirectories() {
        listOf(
            dataDir,
            storageDir,
            extensionsDir,
            prefsDir,
            sourcePrefsDir,
            dbDir,
            cacheDir,
            httpCacheDir,
        ).forEach { dir ->
            dir.mkdirs()
        }
    }

    /** Moves data from builds released under the Mihon name, so the rename keeps the library and logins. */
    internal fun adoptLegacyData(legacy: DesktopPaths) {
        moveIfOnlyLegacyExists(from = legacy.dataDir, to = dataDir)
        moveIfOnlyLegacyExists(from = legacy.cacheDir, to = cacheDir)
        moveIfOnlyLegacyExists(from = File(prefsDir, "mihon_prefs.json"), to = appPrefsFile)
    }

    private fun moveIfOnlyLegacyExists(from: File, to: File) {
        if (to.exists() || !from.exists()) return
        to.parentFile?.mkdirs()
        from.renameTo(to)
    }

    companion object {
        fun default(
            osName: String = System.getProperty("os.name").orEmpty(),
            userHome: String = System.getProperty("user.home").orEmpty(),
            env: Map<String, String> = System.getenv(),
        ): DesktopPaths {
            val current = forAppName("Kybio", osName, userHome, env)
            val legacy = forAppName("Mihon", osName, userHome, env)
            current.adoptLegacyData(legacy)
            return current
        }

        internal fun forAppName(
            appName: String,
            osName: String,
            userHome: String,
            env: Map<String, String>,
        ): DesktopPaths {
            val normalizedOs = osName.lowercase()
            return when {
                "win" in normalizedOs -> {
                    val appData = env["APPDATA"]?.takeIf { it.isNotBlank() }
                        ?.let(::File)
                        ?: File(userHome, "AppData/Roaming")
                    val localAppData = env["LOCALAPPDATA"]?.takeIf { it.isNotBlank() }
                        ?.let(::File)
                        ?: File(userHome, "AppData/Local")
                    DesktopPaths(
                        dataDir = File(appData, appName),
                        cacheDir = File(localAppData, "$appName/Cache"),
                    )
                }

                "mac" in normalizedOs -> {
                    DesktopPaths(
                        dataDir = File(userHome, "Library/Application Support/$appName"),
                        cacheDir = File(userHome, "Library/Caches/$appName"),
                    )
                }

                else -> {
                    val xdgData = env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() }
                        ?.let(::File)
                        ?: File(userHome, ".local/share")
                    val xdgCache = env["XDG_CACHE_HOME"]?.takeIf { it.isNotBlank() }
                        ?.let(::File)
                        ?: File(userHome, ".cache")
                    DesktopPaths(
                        dataDir = File(xdgData, appName.lowercase()),
                        cacheDir = File(xdgCache, appName.lowercase()),
                    )
                }
            }
        }
    }
}
