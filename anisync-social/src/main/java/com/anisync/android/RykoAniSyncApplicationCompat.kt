package com.anisync.android

import android.app.Application

/**
 * Compatibility shell for upstream activity references. RykoApplication is the only Hilt
 * application class and owns process startup for the combined app.
 */
class AniSyncApplication : Application() {
    fun runDeferredInit() = Unit
}
