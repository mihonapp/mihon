package mihon.feature.comments

import kotlin.time.Duration.Companion.minutes

/**
 * Threads already fetched, so coming back to a chapter or reopening a manga doesn't ask the site
 * again for a while.
 */
internal object CommentCache {

    private const val CAPACITY = 128
    private val MAX_AGE = 30.minutes.inWholeMilliseconds

    private class Entry(val thread: CommentThread, val at: Long)

    private val entries = object : LinkedHashMap<Key, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Entry>) = size > CAPACITY
    }

    data class Key(val sourceId: Long, val mangaUrl: String, val chapterUrl: String?, val feed: String)

    @Synchronized
    fun get(key: Key): CommentThread? {
        val entry = entries[key] ?: return null
        if (System.currentTimeMillis() - entry.at > MAX_AGE) {
            entries.remove(key)
            return null
        }
        return entry.thread
    }

    /** Keeps the time of the first fetch, so a thread that keeps growing still expires. */
    @Synchronized
    fun put(key: Key, thread: CommentThread) {
        entries[key] = Entry(thread.settled(), entries[key]?.at ?: System.currentTimeMillis())
    }

    @Synchronized
    fun remove(key: Key) {
        entries.remove(key)
    }
}
