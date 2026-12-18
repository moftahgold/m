package ly.zadalmuslim.app

import android.app.Application
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.nativealarm.AdhanWorkScheduler
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import ly.zadalmuslim.app.util.AdhanAudioCache
import java.io.File

class ZadApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        Log.i("ZadAlarm", "ZadApplication.onCreate: initializing channels, alarms & WorkManager")
        runCatching {
            PermissionHelper.ensureNotificationChannels(this)
            // Keep daily midnight sync & notification channels ready even when app process wakes in background
            AlarmScheduler.ensureDailyRefreshScheduled(this)
            AdhanWorkScheduler.ensurePeriodicSyncAndAudio(this)
            val settings = NusukPreferences(this).load()
            val muezzin = NusukCatalog.muezzins.firstOrNull { it.id == settings.muezzinId }
            if (muezzin?.audioUrl != null && AdhanAudioCache.getCachedFile(this, muezzin.id) == null) {
                AdhanWorkScheduler.enqueueAudioPrefetch(this, muezzin.id)
            }
        }.onFailure { err ->
            Log.e("ZadAlarm", "ZadApplication.onCreate failed to initialize alarm scheduler", err)
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .respectCacheHeaders(false)
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(filesDir, "mushaf_image_cache"))
                    .maxSizeBytes(200L * 1024L * 1024L)
                    .build()
            }
            .build()
    }
}
