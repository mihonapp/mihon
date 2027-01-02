package eu.kanade.tachiyomi.extension

import android.os.Build
import eu.kanade.domain.base.BasePreferences.ExtensionInstaller
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.InstallStep
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import mihon.domain.extension.model.ContentWarning
import org.junit.jupiter.api.Test

class ExtensionAutoUpdateTest {

    private fun loaded(
        pkgName: String = "eu.kanade.tachiyomi.extension.en.test",
        name: String = "Test Extension",
        isShared: Boolean = true,
    ) = Extension.Loaded(
        name = name,
        pkgName = pkgName,
        versionName = "1.0.0",
        versionCode = 1L,
        libVersion = 1.6,
        lang = "en",
        contentWarning = ContentWarning.SAFE,
        isShared = isShared,
        signatures = listOf("sig"),
        pkgFactory = null,
        sources = emptyList(),
        hasUpdate = true,
    )

    private fun notLoaded(
        pkgName: String = "eu.kanade.tachiyomi.extension.en.notloaded",
        name: String = "Not Loaded",
        isShared: Boolean = true,
        reason: Extension.NotLoaded.Reason,
    ) = Extension.NotLoaded(
        name = name,
        pkgName = pkgName,
        versionName = "1.0.0",
        versionCode = 1L,
        isShared = isShared,
        contentWarning = ContentWarning.SAFE,
        signatures = listOf("sig"),
        hasUpdate = true,
        reason = reason,
    )

    @Test
    fun `untrusted extensions are never eligible for auto-update`() {
        val ext = notLoaded(
            isShared = false,
            reason = Extension.NotLoaded.Reason.Untrusted("sig"),
        )

        canAutoUpdateExtension(
            extension = ext,
            installer = ExtensionInstaller.PRIVATE,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            canRequestPackageInstalls = { true },
            isShizukuReady = { true },
        ) shouldBe false
    }

    @Test
    fun `privately installed extensions are always eligible regardless of installer`() {
        val ext = loaded(isShared = false)

        canAutoUpdateExtension(
            extension = ext,
            installer = ExtensionInstaller.LEGACY,
            sdkInt = Build.VERSION_CODES.P,
            canRequestPackageInstalls = { false },
            isShizukuReady = { false },
        ) shouldBe true
    }

    @Test
    fun `shared extension eligibility matches installer capabilities`() {
        val ext = loaded(isShared = true)

        canAutoUpdateExtension(
            extension = ext,
            installer = ExtensionInstaller.LEGACY,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            canRequestPackageInstalls = { true },
            isShizukuReady = { true },
        ) shouldBe false

        canAutoUpdateExtension(
            extension = ext,
            installer = ExtensionInstaller.PRIVATE,
            sdkInt = Build.VERSION_CODES.P,
            canRequestPackageInstalls = { false },
            isShizukuReady = { false },
        ) shouldBe true

        canAutoUpdateExtension(
            extension = ext,
            installer = ExtensionInstaller.SHIZUKU,
            sdkInt = Build.VERSION_CODES.P,
            canRequestPackageInstalls = { false },
            isShizukuReady = { true },
        ) shouldBe true

        canAutoUpdateExtension(
            extension = ext,
            installer = ExtensionInstaller.SHIZUKU,
            sdkInt = Build.VERSION_CODES.P,
            canRequestPackageInstalls = { false },
            isShizukuReady = { false },
        ) shouldBe false

        canAutoUpdateExtension(
            extension = ext,
            installer = ExtensionInstaller.PACKAGEINSTALLER,
            sdkInt = Build.VERSION_CODES.R,
            canRequestPackageInstalls = { true },
            isShizukuReady = { false },
        ) shouldBe false

        canAutoUpdateExtension(
            extension = ext,
            installer = ExtensionInstaller.PACKAGEINSTALLER,
            sdkInt = Build.VERSION_CODES.S,
            canRequestPackageInstalls = { false },
            isShizukuReady = { false },
        ) shouldBe false

        canAutoUpdateExtension(
            extension = ext,
            installer = ExtensionInstaller.PACKAGEINSTALLER,
            sdkInt = Build.VERSION_CODES.S,
            canRequestPackageInstalls = { true },
            isShizukuReady = { false },
        ) shouldBe true
    }

    @Test
    fun `auto-update off notifies all updatable extensions without installing`() = runTest {
        val extA = loaded(pkgName = "pkg.a", name = "Ext A")
        val extB = loaded(pkgName = "pkg.b", name = "Ext B")
        val attempted = mutableListOf<String>()
        var notified: List<String>? = null

        updateAndNotifyExtensions(
            updatable = listOf(extA, extB),
            autoUpdateEnabled = false,
            canAutoUpdate = { true },
            updateExtension = {
                attempted += it.pkgName
                flowOf(InstallStep.Installed)
            },
            promptUpdates = { notified = it },
        )

        attempted.shouldBeEmpty()
        notified.orEmpty() shouldContainExactly listOf("Ext A", "Ext B")
    }

    @Test
    fun `auto-update notifies only skipped or failed extensions`() = runTest {
        val ok = loaded(pkgName = "pkg.ok", name = "Succeeded")
        val failed = loaded(pkgName = "pkg.fail", name = "Failed")
        val skipped = notLoaded(
            pkgName = "pkg.skip",
            name = "Skipped",
            reason = Extension.NotLoaded.Reason.Untrusted("sig"),
        )
        val attempted = mutableListOf<String>()
        var notified: List<String>? = null

        updateAndNotifyExtensions(
            updatable = listOf(ok, failed, skipped),
            autoUpdateEnabled = true,
            canAutoUpdate = { it.pkgName != skipped.pkgName },
            updateExtension = {
                attempted += it.pkgName
                when (it.pkgName) {
                    ok.pkgName -> flowOf(InstallStep.Downloading, InstallStep.Installing, InstallStep.Installed)
                    else -> flowOf(InstallStep.Downloading, InstallStep.Error)
                }
            },
            promptUpdates = { notified = it },
        )

        attempted shouldContainExactly listOf("pkg.ok", "pkg.fail")
        notified.orEmpty() shouldContainExactly listOf("Failed", "Skipped")
    }

    @Test
    fun `auto-update does not notify when all updates succeed`() = runTest {
        val extA = loaded(pkgName = "pkg.a", name = "Ext A")
        var promptCalls = 0

        updateAndNotifyExtensions(
            updatable = listOf(extA),
            autoUpdateEnabled = true,
            canAutoUpdate = { true },
            updateExtension = { flowOf(InstallStep.Pending, InstallStep.Installed) },
            promptUpdates = { promptCalls++ },
        )

        promptCalls shouldBe 0
    }
}
