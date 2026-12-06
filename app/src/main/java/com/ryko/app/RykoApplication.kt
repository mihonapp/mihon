package com.ryko.app

import android.app.Application
import com.ryko.app.data.news.RykoNewsScheduler
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class RykoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        RykoNewsScheduler.schedule(this)
        RykoNewsScheduler.watchConnectivity(this)
    }
}
