package mihon.desktop.ui.manga

import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.chapter.model.Chapter

private const val LAST_CHAPTER_PREF_PREFIX = "desktop_last_chapter_"

fun lastChapterPreference(preferenceStore: PreferenceStore, mangaId: Long): Preference<Long> {
    return preferenceStore.getLong("$LAST_CHAPTER_PREF_PREFIX$mangaId", -1L)
}

/**
 * Resolves the chapter ID that the chapter list should scroll to:
 * 1. The last clicked/opened chapter for this manga, if still present in [chapters].
 * 2. Otherwise, the first in-progress unread chapter (`lastPageRead > 0`).
 * 3. Otherwise, the first read chapter in display order.
 */
fun resolveScrollTargetChapterId(
    chapters: List<Chapter>,
    lastClickedChapterId: Long,
): Long? {
    if (chapters.isEmpty()) return null
    if (lastClickedChapterId > 0L && chapters.any { it.id == lastClickedChapterId }) {
        return lastClickedChapterId
    }
    return chapters.firstOrNull { !it.read && it.lastPageRead > 0 }?.id
        ?: chapters.firstOrNull { it.read }?.id
}

fun computeLazyColumnScrollIndex(headerItemCount: Int, chapterIndex: Int): Int {
    if (chapterIndex < 0) return 0
    return (headerItemCount + chapterIndex - 1).coerceAtLeast(0)
}
