package eu.kanade.tachiyomi.extension.util

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.withStarted
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * Runs [open] once the app is on screen, since Android silently drops screens opened from the background.
 */
suspend fun openInstallPrompt(open: () -> Unit) {
    val processInfo = RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
    // The lifecycle takes a moment to notice that the app was left
    if (processInfo.importance != RunningAppProcessInfo.IMPORTANCE_FOREGROUND) delay(1.seconds)
    ProcessLifecycleOwner.get().lifecycle.withStarted(open)
}
