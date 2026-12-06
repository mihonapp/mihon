package com.ryko.app

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import okio.Path.Companion.toPath
import com.ryko.app.data.anilist.AniListClient
import com.ryko.app.data.news.RykoNewsScheduler
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class RykoApplication : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        AniListClient.initialize(this)
        RykoNewsScheduler.schedule(this)
        RykoNewsScheduler.watchConnectivity(this)
    }

    override fun newImageLoader(context: Context): ImageLoader =
        ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("ryko_image_cache").absolutePath.toPath())
                    .maxSizeBytes(256L * 1024L * 1024L)
                    .build()
            }
            .build()
}
