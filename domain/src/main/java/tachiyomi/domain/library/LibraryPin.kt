package tachiyomi.domain.library

import tachiyomi.domain.manga.model.MangaUpdate
import kotlin.random.Random

fun shouldPinLibrarySelection(pinned: Collection<Boolean>): Boolean {
    return pinned.any { !it }
}

fun removeFromLibraryUpdate(id: Long): MangaUpdate {
    return MangaUpdate(id) {
        favoriteAt = null
        pinned = false
    }
}

fun <T> List<T>.sortedPinnedFirst(
    isPinned: (T) -> Boolean,
    comparator: Comparator<in T>,
): List<T> {
    val (pinned, unpinned) = partition(isPinned)
    return pinned.sortedWith(comparator) + unpinned.sortedWith(comparator)
}

fun <T> List<T>.shuffledPinnedFirst(
    isPinned: (T) -> Boolean,
    seed: Int,
): List<T> {
    val random = Random(seed)
    val (pinned, unpinned) = partition(isPinned)
    return pinned.shuffled(random) + unpinned.shuffled(random)
}
