package com.anisync.android

import android.app.Application

/**
 * Library-safe compatibility application type for upstream components that reference
 * AniSyncApplication. RykoApplication is the only @HiltAndroidApp entry point.
 */
class AniSyncApplication : Application() {
    fun runDeferredInit() = Unit
}
