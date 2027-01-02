package tachiyomi.domain.chapter.model

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.transformLatest
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

sealed interface ContentAccess {
    data object Open : ContentAccess
    data object Unlocked : ContentAccess
    data object Locked : ContentAccess
    data class Scheduled(override val unlockAt: Instant) : ContentAccess

    val unlockAt: Instant?
        get() = null

    val code: Int
        get() = when (this) {
            Open -> 0
            Unlocked -> 1
            Locked -> 2
            is Scheduled -> 3
        }

    fun isLockedAt(now: Instant = Clock.System.now()): Boolean = when (this) {
        Open, Unlocked -> false
        Locked -> true
        is Scheduled -> unlockAt > now
    }

    companion object {
        /** The access stored as [code], [Locked] for anything that can't be read back, so it's never shown as open. */
        fun of(code: Int, unlockAt: Instant?): ContentAccess = when (code) {
            0 -> Open
            1 -> Unlocked
            3 -> unlockAt?.let(::Scheduled) ?: Locked
            else -> Locked
        }
    }
}

fun Flow<List<Chapter>>.reemitOnUnlock(): Flow<List<Chapter>> = transformLatest { chapters ->
    emit(chapters)
    chapters.mapNotNull { it.contentAccess.unlockAt }
        .filter { it > Clock.System.now() }
        .distinct()
        .sorted()
        .forEach { unlockAt ->
            delay(unlockAt - Clock.System.now() + 1.seconds)
            emit(chapters)
        }
}
