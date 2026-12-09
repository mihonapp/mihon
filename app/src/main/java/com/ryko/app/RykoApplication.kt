package com.ryko.app

import android.app.Application
import android.content.Context
import android.os.Build
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.svg.SvgDecoder
import coil3.request.crossfade
import okio.Path.Companion.toPath
import com.ryko.app.data.anilist.AniListClient
import com.ryko.app.data.anilist.AniListApolloClient
import com.ryko.app.data.news.RykoNewsScheduler
import com.ryko.app.data.images.RykoImageHttpClient
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class RykoApplication : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        AniListClient.initialize(this)
        AniListApolloClient.initialize(this)
        RykoNewsScheduler.schedule(this)
        RykoNewsScheduler.watchConnectivity(this)
    }

    override fun newImageLoader(context: Context): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                // Use AniSync's browser-UA image transport: several image CDNs reject
                // Coil's default OkHttp user-agent and otherwise leave avatars/covers blank.
                add(OkHttpNetworkFetcherFactory(callFactory = { RykoImageHttpClient.client }))
                if (Build.VERSION.SDK_INT >= 28) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
                add(SvgDecoder.Factory())
            }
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
            .crossfade(true)
            .build()
}
