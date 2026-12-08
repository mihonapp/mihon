package mihon.desktop

import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class DesktopPathsTest {

    private fun windowsPaths(appName: String, home: File) = DesktopPaths.forAppName(
        appName = appName,
        osName = "Windows 11",
        userHome = home.path,
        env = mapOf(
            "APPDATA" to File(home, "Roaming").path,
            "LOCALAPPDATA" to File(home, "Local").path,
        ),
    )

    @Test
    fun `moves data and cache left by Mihon builds to the Kybio folders`(@TempDir home: File) {
        val legacy = windowsPaths("Mihon", home)
        File(legacy.dbDir.apply { mkdirs() }, "tachiyomi.db").writeText("library")
        File(legacy.prefsDir.apply { mkdirs() }, "mihon_prefs.json").writeText("{\"dark\":true}")
        File(legacy.cacheDir.apply { mkdirs() }, "cookies.json").writeText("cookies")
        val current = windowsPaths("Kybio", home)

        current.adoptLegacyData(legacy)

        current.databaseFile.readText() shouldBe "library"
        current.appPrefsFile.readText() shouldBe "{\"dark\":true}"
        current.cookiesFile.readText() shouldBe "cookies"
        legacy.dataDir.exists().shouldBeFalse()
    }

    @Test
    fun `keeps existing Kybio data untouched`(@TempDir home: File) {
        val legacy = windowsPaths("Mihon", home)
        File(legacy.dbDir.apply { mkdirs() }, "tachiyomi.db").writeText("old library")
        val current = windowsPaths("Kybio", home)
        File(current.dbDir.apply { mkdirs() }, "tachiyomi.db").writeText("new library")

        current.adoptLegacyData(legacy)

        current.databaseFile.readText() shouldBe "new library"
        legacy.databaseFile.readText() shouldBe "old library"
    }

    @Test
    fun `uses a lower-case folder name on Linux`(@TempDir home: File) {
        val paths = DesktopPaths.forAppName("Kybio", "Linux", home.path, emptyMap())

        paths.dataDir shouldBe File(home, ".local/share/kybio")
    }
}
