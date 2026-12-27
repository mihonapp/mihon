package eu.kanade.tachiyomi.extension.util

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.InstallStep
import eu.kanade.tachiyomi.util.system.hasMiuiPackageInstaller
import eu.kanade.tachiyomi.util.system.toast
import logcat.LogPriority
import mihon.app.di.appGraph
import tachiyomi.core.common.util.system.logcat
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Activity used to install extensions, because we can only receive the result of the installation
 * with [startActivityForResult], which we need to update the UI.
 */
class ExtensionInstallActivity : Activity() {

    @Inject private lateinit var extensionManager: ExtensionManager

    private val downloadId by lazy { intent.getLongExtra(ExtensionInstaller.EXTRA_DOWNLOAD_ID, -1) }
    private var hasResult = false

    // MIUI package installer bug workaround
    private var ignoreUntil: TimeMark? = null
    private var ignoreResult = false
    private var hasIgnoredResult = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appGraph.inject(this)
        if (savedInstanceState != null) {
            hasIgnoredResult = savedInstanceState.getBoolean(STATE_IGNORED_RESULT)
            return
        }

        @Suppress("DEPRECATION")
        val installIntent = Intent(Intent.ACTION_INSTALL_PACKAGE)
            .setDataAndType(intent.data, intent.type)
            .putExtra(Intent.EXTRA_RETURN_RESULT, true)
            .setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

        if (hasMiuiPackageInstaller) {
            ignoreResult = true
            ignoreUntil = TimeSource.Monotonic.markNow() + 1.seconds
        }

        try {
            startActivityForResult(installIntent, INSTALL_REQUEST_CODE)
        } catch (error: Exception) {
            // Either install package can't be found (probably bots) or there's a security exception
            // with the download manager. Nothing we can workaround.
            toast(error.message)
            updateInstallStep(InstallStep.Error)
            finish()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (ignoreResult && ignoreUntil?.hasNotPassedNow() == true) {
            hasIgnoredResult = true
            return
        }
        if (requestCode == INSTALL_REQUEST_CODE) {
            checkInstallationResult(resultCode)
        }
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_IGNORED_RESULT, hasIgnoredResult)
    }

    override fun onStart() {
        super.onStart()
        if (hasIgnoredResult) {
            checkInstallationResult(RESULT_CANCELED)
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!isFinishing) return
        // Closed along with the installer, before it was answered
        updateInstallStep(InstallStep.Idle)
        intent.data?.let { contentResolver.delete(it, null, null) }
    }

    private fun checkInstallationResult(resultCode: Int) {
        val newStep = when (resultCode) {
            RESULT_OK -> InstallStep.Installed
            RESULT_CANCELED -> InstallStep.Idle
            else -> {
                logcat(LogPriority.INFO) { "The installer reported a failure ($resultCode)" }
                InstallStep.Error
            }
        }
        updateInstallStep(newStep)
    }

    private fun updateInstallStep(step: InstallStep) {
        // A failed launch is followed by a cancelled result
        if (hasResult) return
        hasResult = true
        extensionManager.updateInstallStep(downloadId, step)
    }
}

private const val INSTALL_REQUEST_CODE = 500
private const val STATE_IGNORED_RESULT = "ignored_result"
