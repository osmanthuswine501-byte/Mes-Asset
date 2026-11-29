package com.rostomusic.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.rostomusic.app.core.art.EmbeddedArtFetcher
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class RostoApplication : Application(), ImageLoaderFactory {
    @javax.inject.Inject lateinit var artistPrefetcher: com.rostomusic.app.data.repo.ArtistPrefetcher
    @javax.inject.Inject lateinit var motionPrefetcher: com.rostomusic.app.data.apple.MotionPrefetcher

    override fun onCreate() {
        super.onCreate()
        // Crashes are kept on the phone, for the user to share from the settings.
        com.rostomusic.app.core.diag.CrashLog.install(this)
        // Artist photos and their colours are fetched in the background, ahead of their pages.
        artistPrefetcher.start()
        // With animated covers on, every animation of the library is saved ahead.
        motionPrefetcher.start()
    }

    /**
     * Covers are decoded once, then served from memory or from files on disk (also the photos and
     * first frames of animations saved ahead, hence the room).
     */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(EmbeddedArtFetcher.Factory()) }
            .crossfade(true)
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.2).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("covers")).maxSizeBytes(256L * 1024 * 1024).build() }
            .respectCacheHeaders(false)
            .build()
}
