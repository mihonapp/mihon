package tachiyomi.domain.chapter.model

import kotlin.time.Instant

sealed interface ContentAccess {
    data object Open : ContentAccess
    data object Unlocked : ContentAccess
    data object Locked : ContentAccess
    data class Scheduled(val unlockAt: Instant) : ContentAccess

    fun isLockedAt(now: Instant): Boolean = when (this) {
        Open, Unlocked -> false
        Locked -> true
        is Scheduled -> unlockAt > now
    }

    val code: Int
        get() = when (this) {
            Open -> 0
            Unlocked -> 1
            Locked -> 2
            is Scheduled -> 3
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
