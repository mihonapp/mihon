package mihon.fork

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import mihon.data.lansync.LanSyncSync
import mihon.data.remote.RangeCbzReader
import mihon.data.remote.RemoteMirror

/**
 * Thin facade consolidating custom fork hooks called from upstream Mihon files
 * (Master Blueprint §6: Mihon Fork Hygiene & Upstream Mergeability).
 *
 * Upstream files should call 1–3 line methods on [ForkHooks] instead of embedding
 * fork-specific business logic directly, keeping merges from `mihonapp/mihon` clean.
 */
@Inject
@SingleIn(AppScope::class)
class ForkHooks(
    val remoteMirror: RemoteMirror,
    val lanSync: LanSyncSync,
) {

    /** Notifies the sliding-window prefetcher that the reader moved to [currentIndex]. */
    fun onReaderChapterFocused(orderedRemoteChapters: List<List<String>>, currentIndex: Int) {
        remoteMirror.focusPrefetchWindow(orderedRemoteChapters, currentIndex)
    }

    /** Attempts HTTP `Range` CBZ streaming for a chapter stored on the NAS. */
    fun openRemoteChapterStream(segments: List<String>): RangeCbzReader.OpenResult? =
        remoteMirror.openRangeStream(segments)

    /** Triggers a best-effort pull from linked peers when the app comes to the foreground. */
    fun onAppForegrounded() {
        lanSync.syncSoon()
    }
}
