package eu.kanade.tachiyomi.extension.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import eu.kanade.tachiyomi.util.system.getParcelableExtraCompat
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import kotlin.time.Duration.Companion.seconds

/**
 * Opens the system's install confirmation in the app's task, and cancels the install when it's closed without an
 * answer. The service can only open it in a separate task, which is easily lost when leaving the app.
 */
class ExtensionInstallConfirmActivity : Activity() {

    private val packageInstaller by lazy { applicationContext.packageManager.packageInstaller }
    private val sessionId by lazy { intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) }

    private val handler = Handler(Looper.getMainLooper())
    private val closedWithoutResult = Runnable { if (wasOpened && !hasResult) onConfirmationClosed() }
    private var wasOpened = false
    private var hasResult = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            wasOpened = true
            return
        }

        try {
            startActivityForResult(intent.getParcelableExtraCompat<Intent>(Intent.EXTRA_INTENT)!!, CONFIRM_REQUEST_CODE)
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Failed to open the install confirmation" }
            cancelInstall()
            finish()
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(closedWithoutResult)
        wasOpened = true
    }

    override fun onResume() {
        super.onResume()
        // Android 12 to 14 lose the result when installing apps gets allowed from the confirmation. Posted because
        // rotating resumes this for an instant with the confirmation still open.
        val _ = handler.post(closedWithoutResult)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        onConfirmationClosed()
    }

    private fun onConfirmationClosed() {
        hasResult = true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) cancelUnlessAccepted()
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing && !hasResult) cancelInstall()
    }

    /**
     * Before Android 14, tapping outside the confirmation closes it without an answer and with the same result as
     * accepting it. Only accepting it moves the session's progress.
     */
    private fun cancelUnlessAccepted() {
        val unansweredProgress = intent.getFloatExtra(EXTRA_PROGRESS, -1f)
        val _ = handler.postDelayed(
            { if (packageInstaller.getSessionInfo(sessionId)?.progress == unansweredProgress) cancelInstall() },
            5.seconds.inWholeMilliseconds,
        )
    }

    private fun cancelInstall() {
        // Fails when the session is already finished
        val _ = runCatching { packageInstaller.abandonSession(sessionId) }
    }

    companion object {
        private const val EXTRA_PROGRESS = "ExtensionInstallConfirmActivity.extra.PROGRESS"

        fun getIntent(context: Context, session: PackageInstaller.SessionInfo, confirmation: Intent): Intent {
            return Intent(context, ExtensionInstallConfirmActivity::class.java)
                .putExtra(PackageInstaller.EXTRA_SESSION_ID, session.sessionId)
                .putExtra(EXTRA_PROGRESS, session.progress)
                .putExtra(Intent.EXTRA_INTENT, confirmation)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}

private const val CONFIRM_REQUEST_CODE = 501
