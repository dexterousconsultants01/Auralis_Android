package com.auralis.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache

class AuralisApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Favorites.init(); Playlists.init(); Recents.init(); Artists.init()
        Downloads.init(this)
    }

    /** One shared image loader: memory + disk cache, cross-fade, and video-frame thumbnails for the Videos tab. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components { add(VideoFrameDecoder.Factory()) }
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.22).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("img")).maxSizeBytes(150L * 1024 * 1024).build() }
        .crossfade(180)
        .okHttpClient(Http.client)
        .respectCacheHeaders(false)
        .build()
}
