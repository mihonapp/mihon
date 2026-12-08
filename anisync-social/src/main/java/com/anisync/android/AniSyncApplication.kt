package com.anisync.android

import android.app.Application

/** Compatibility shell for upstream classes; RykoApplication owns Hilt and process startup. */
class AniSyncApplication : Application() {
    fun runDeferredInit() = Unit
}
