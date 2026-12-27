package eu.kanade.tachiyomi.extension.installer

import android.net.Uri
import androidx.annotation.CallSuper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.InstallStep
import eu.kanade.tachiyomi.extension.util.ExtensionInstallService
import logcat.LogPriority
import mihon.app.di.appGraph
import tachiyomi.core.common.util.system.logcat
import java.util.Collections
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * Base implementation class for extension installer. To be used inside [ExtensionInstallService].
 */
@OptIn(ExperimentalAtomicApi::class)
abstract class Installer(private val service: ExtensionInstallService) {

    private val extensionManager: ExtensionManager by lazy { service.appGraph.extensionManager }

    private var waitingInstall = AtomicReference<Entry?>(null)

    // Guarded by itself: cancellation comes from any thread, not only main
    private val queue = Collections.synchronizedList(mutableListOf<Entry>())

    // Stopping with it keeps the service alive when another start is already on its way
    private var lastStartId = 0

    private val cancelListener: (Long) -> Unit = { downloadId -> cancelQueue(downloadId) }

    /**
     * Installer readiness. If false, queue check will not run.
     *
     * @see checkQueue
     */
    abstract var ready: Boolean

    /**
     * Add an item to install queue.
     *
     * @param downloadId Download ID as known by [ExtensionManager]
     * @param uri Uri of APK to install
     * @param startId Start ID of the service start that brought this item
     */
    fun addToQueue(downloadId: Long, uri: Uri, startId: Int) {
        synchronized(queue) {
            lastStartId = startId
            queue.add(Entry(downloadId, uri))
        }
        checkQueue()
    }

    /**
     * Proceeds to install the APK of this entry inside this method. Call [continueQueue]
     * when the install process for this entry is finished to continue the queue.
     *
     * @param entry The [Entry] of item to process
     * @see continueQueue
     */
    @CallSuper
    open fun processEntry(entry: Entry) {
        // From the background this doesn't extend the time, and makes Android refuse the installs still downloading
        if (ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            service.restartTimeLimit()
        }
        extensionManager.setInstalling(entry.downloadId)
    }

    /**
     * Called before queue continues. Override this to handle when the removed entry is
     * currently being processed.
     *
     * @return true if this entry can be removed from queue.
     */
    open fun cancelEntry(entry: Entry): Boolean {
        return true
    }

    /**
     * Tells the queue to continue processing the next entry and updates the install step
     * of the completed entry ([waitingInstall]) to [ExtensionManager].
     *
     * @param resultStep new install step for the processed entry.
     * @see waitingInstall
     */
    fun continueQueue(resultStep: InstallStep) {
        val completedEntry = waitingInstall.exchange(null)
        if (completedEntry != null) {
            extensionManager.updateInstallStep(completedEntry.downloadId, resultStep)
            checkQueue()
        }
    }

    /**
     * Checks the queue. The provided service will be stopped if the queue is empty.
     * Will not be run when not ready.
     *
     * @see ready
     */
    fun checkQueue() {
        if (!ready) {
            return
        }
        val nextEntry = synchronized(queue) {
            if (queue.isEmpty()) {
                service.stopSelf(lastStartId)
                return
            }
            if (!waitingInstall.compareAndSet(null, queue.first())) return
            queue.removeAt(0)
        }
        processEntry(nextEntry)
    }

    /**
     * Call this method when the provided service is destroyed.
     */
    @CallSuper
    open fun onDestroy() {
        cancelListeners -= cancelListener
        val remaining = synchronized(queue) {
            val activeEntry = waitingInstall.exchange(null)
            (listOfNotNull(activeEntry) + queue).also { queue.clear() }
        }
        remaining.forEach {
            logcat(LogPriority.INFO) { "The installer stopped before installing ${it.downloadId}" }
            extensionManager.updateInstallStep(it.downloadId, InstallStep.Error)
        }
    }

    protected fun getActiveEntry(): Entry? = waitingInstall.load()

    /**
     * Cancels queue for the provided download ID if exists.
     *
     * @param downloadId Download ID as known by [ExtensionManager]
     */
    private fun cancelQueue(downloadId: Long) {
        val waitingInstall = this.waitingInstall.load()
        // Every new install cancels its own previous attempt first, which mustn't hit another extension's install
        val toCancel = synchronized(queue) { queue.find { it.downloadId == downloadId } }
            ?: waitingInstall?.takeIf { it.downloadId == downloadId }
            ?: return
        if (cancelEntry(toCancel)) {
            queue.remove(toCancel)
            if (waitingInstall == toCancel && this.waitingInstall.compareAndSet(toCancel, null)) {
                // Currently processing removed entry, continue queue
                checkQueue()
            }
            extensionManager.updateInstallStep(downloadId, InstallStep.Idle)
        }
    }

    /**
     * Install item to queue.
     *
     * @param downloadId Download ID as known by [ExtensionManager]
     * @param uri Uri of APK to install
     */
    data class Entry(val downloadId: Long, val uri: Uri)

    init {
        cancelListeners += cancelListener
    }

    companion object {
        private val cancelListeners = CopyOnWriteArraySet<(Long) -> Unit>()

        /**
         * Attempts to cancel the installation entry for the provided download ID.
         *
         * Runs on the calling thread, so the cancellation is done by the time this returns.
         *
         * @param downloadId Download ID as known by [ExtensionManager]
         */
        fun cancelInstallQueue(downloadId: Long) {
            cancelListeners.forEach { it(downloadId) }
        }
    }
}
