package ly.zadalmuslim.app

import android.app.Application
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.di.AppContainer
import ly.zadalmuslim.app.model.MushafImageSources
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.nativealarm.AdhanWorkScheduler
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import ly.zadalmuslim.app.util.AdhanAudioCache
import java.io.File
import java.util.concurrent.TimeUnit

class ZadApplication : Application(), ImageLoaderFactory {

    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        Log.i("ZadAlarm", "ZadApplication.onCreate: initializing channels, alarms & WorkManager")
        runCatching {
            PermissionHelper.ensureNotificationChannels(this)
            // Keep daily midnight sync & notification channels ready even when app process wakes in background
            AlarmScheduler.ensureDailyRefreshScheduled(this)
            AdhanWorkScheduler.ensurePeriodicSyncAndAudio(this)
            AdhanWorkScheduler.ensureAlarmSafetyCheck(this)
            ly.zadalmuslim.app.data.AdhanIntegrityWorker.ensureScheduled(this)
        }.onFailure { err ->
            Log.e("ZadAlarm", "ZadApplication.onCreate failed to initialize alarm scheduler", err)
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient(
                container.okHttpClient.newBuilder()
                    .connectTimeout(MushafImageSources.REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .readTimeout(MushafImageSources.REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .build()
            )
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
