package eu.kanade.tachiyomi.extension

import eu.kanade.domain.base.BasePreferences.ExtensionInstaller
import eu.kanade.tachiyomi.extension.model.Extension
import mihon.domain.extension.model.ContentWarning
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AutoUpdatableExtensionsTest {

    private fun sharedExtension(pkgName: String) = Extension.Loaded(
        name = pkgName,
        pkgName = pkgName,
        versionName = "1.0.0",
        versionCode = 1,
        libVersion = 1.4,
        lang = "en",
        contentWarning = ContentWarning.SAFE,
        isShared = true,
        signatures = emptyList(),
        pkgFactory = null,
        sources = emptyList(),
    )

    private fun privateExtension(pkgName: String) = Extension.Loaded(
        name = pkgName,
        pkgName = pkgName,
        versionName = "1.0.0",
        versionCode = 1,
        libVersion = 1.4,
        lang = "en",
        contentWarning = ContentWarning.SAFE,
        isShared = false,
        signatures = emptyList(),
        pkgFactory = null,
        sources = emptyList(),
    )

    private fun notLoadedExtension(pkgName: String) = Extension.NotLoaded(
        name = pkgName,
        pkgName = pkgName,
        versionName = "1.0.0",
        versionCode = 1,
        isShared = true,
        contentWarning = ContentWarning.SAFE,
        signatures = emptyList(),
        reason = Extension.NotLoaded.Reason.Untrusted("hash"),
    )

    @Test
    fun `shizuku installer auto-updates every shared extension without checking the install source`() {
        val updates = listOf(sharedExtension("shared"), privateExtension("private"), notLoadedExtension("not-loaded"))

        val result = updates.autoUpdatable(ExtensionInstaller.SHIZUKU) { false }

        assertEquals(listOf("shared", "not-loaded"), result.map { it.pkgName })
    }

    @Test
    fun `session installer auto-updates only shared extensions this app can update without user action`() {
        val updates = listOf(sharedExtension("owned"), sharedExtension("foreign"), privateExtension("private"))
        val updatable = setOf("owned")

        val result = updates.autoUpdatable(ExtensionInstaller.PACKAGEINSTALLER) { it in updatable }

        assertEquals(listOf("owned"), result.map { it.pkgName })
    }

    @Test
    fun `session installer auto-updates nothing when it can't update any package`() {
        val updates = listOf(sharedExtension("a"), sharedExtension("b"))

        val result = updates.autoUpdatable(ExtensionInstaller.PACKAGEINSTALLER) { false }

        assertEquals(emptyList<Extension.Installed>(), result)
    }

    @Test
    fun `legacy and private installers never auto-update`() {
        val updates = listOf(sharedExtension("a"))

        assertEquals(emptyList<Extension.Installed>(), updates.autoUpdatable(ExtensionInstaller.LEGACY) { true })
        assertEquals(emptyList<Extension.Installed>(), updates.autoUpdatable(ExtensionInstaller.PRIVATE) { true })
    }
}
