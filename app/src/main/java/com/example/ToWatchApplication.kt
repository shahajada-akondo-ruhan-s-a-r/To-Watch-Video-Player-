package com.example

import android.app.Application
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.ui.components.VaultThumbnailFetcher
import com.example.ui.components.VaultThumbnailKeyer
import com.example.ui.components.VideoNativeThumbnailFetcher
import com.example.ui.components.VideoThumbnailKeyer
import java.io.File

class ToWatchApplication : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        com.example.utils.ToWatchNotificationManager.registerChannels(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(VideoThumbnailKeyer())
                add(VideoNativeThumbnailFetcher.Factory(applicationContext))
                add(VaultThumbnailKeyer())
                add(VaultThumbnailFetcher.Factory(applicationContext))
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.28)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "coil_image_cache"))
                    .maxSizeBytes(80L * 1024L * 1024L)
                    .build()
            }
            .bitmapConfig(Bitmap.Config.RGB_565)
            .allowHardware(false)
            .respectCacheHeaders(false)
            .crossfade(80)
            .build()
    }
}
