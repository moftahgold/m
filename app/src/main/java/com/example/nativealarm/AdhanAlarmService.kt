package com.example.nativealarm

import android.app.ActivityOptions
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.R
import com.example.data.NusukPreferences
import com.example.model.NusukCatalog
import com.example.util.AdhanAudioCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class AdhanAlarmService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var screenWakeLock: PowerManager.WakeLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var activeVibrator: Vibrator? = null
    private var toneGenerator: ToneGenerator? = null
    private var toneLoopRunnable: Runnable? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var prepareTimeoutRunnable: Runnable? = null
    private var isAsyncMediaPrepared: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_ADHAN) {
            stopAlarmAndService(notifyActivity = true)
            return START_NOT_STICKY
        }

        PermissionHelper.ensureNotificationChannels(this)
        acquireWakeLock()

        val settings = NusukPreferences(this).load()
        val prayerName = intent?.getStringExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME) ?: "الفجر"
        val muezzinId = intent?.getStringExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID) ?: settings.muezzinId
        val cityName = intent?.getStringExtra(AdhanAlarmActivity.EXTRA_CITY_NAME) ?: settings.cityNameAr
        val isTest = intent?.getBooleanExtra(AdhanAlarmActivity.EXTRA_IS_TEST, false) ?: false
        val muezzin = NusukCatalog.muezzins.firstOrNull { it.id == muezzinId }
            ?: NusukCatalog.muezzins.first()

        val alarmActivityIntent = Intent(this, AdhanAlarmActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME, prayerName)
            putExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID, muezzin.id)
            putExtra(AdhanAlarmActivity.EXTRA_CITY_NAME, cityName)
            putExtra(AdhanAlarmActivity.EXTRA_IS_TEST, isTest)
            putExtra(AdhanAlarmActivity.EXTRA_MANAGED_BY_SERVICE, true)
        }

        val fullScreenPending = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val creatorOptions = ActivityOptions.makeBasic()
                .setPendingIntentCreatorBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                )
            PendingIntent.getActivity(
                this,
                3001,
                alarmActivityIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                creatorOptions.toBundle()
            )
        } else {
            PendingIntent.getActivity(
                this,
                3001,
                alarmActivityIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val stopPending = PendingIntent.getService(
            this,
            3002,
            Intent(this, AdhanAlarmService::class.java).apply { action = ACTION_STOP_ADHAN },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val canFullScreen = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { nm.canUseFullScreenIntent() }.getOrDefault(true)
        } else {
            true
        }

        val primaryNotification = NotificationCompat.Builder(this, PermissionHelper.CHANNEL_ADHAN_ALARM)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("حان الآن موعد أذان $prayerName")
            .setContentText("${muezzin.nameAr} • $cityName")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPending, true)
            .setContentIntent(fullScreenPending)
            .setDeleteIntent(stopPending)
            .addAction(0, "إيقاف الأذان", stopPending)
            .build()

        val foregroundStarted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    AdhanAlarmActivity.ADHAN_NOTIFICATION_ID,
                    primaryNotification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(AdhanAlarmActivity.ADHAN_NOTIFICATION_ID, primaryNotification)
            }
        }.isSuccess

        if (!foregroundStarted) {
            // Post audible fallback notification so user still wakes up if FGS start was restricted
            val fallbackNotification = NotificationCompat.Builder(this, PermissionHelper.CHANNEL_ADHAN_FALLBACK)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("حان الآن موعد أذان $prayerName")
                .setContentText("${muezzin.nameAr} • $cityName")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setFullScreenIntent(fullScreenPending, true)
                .setContentIntent(fullScreenPending)
                .build()
            runCatching { nm.notify(AdhanAlarmActivity.ADHAN_NOTIFICATION_ID, fallbackNotification) }
        }

        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        configureVolumeAndFocus(settings.adhanVolumePercent, alarmAttrs)
        triggerAlarmVibration(alarmAttrs)
        startAdhanPlayback(muezzin.id, muezzin.audioUrl, alarmAttrs, muted = settings.adhanVolumePercent <= 0)

        // Ensure screen physically turns on and try bringing AdhanAlarmActivity to foreground
        wakeScreenBriefly()
        launchFullScreenAlarmUi(fullScreenPending, alarmActivityIntent, canFullScreen)

        return START_NOT_STICKY
    }

    private fun launchFullScreenAlarmUi(
        fullScreenPending: PendingIntent,
        alarmActivityIntent: Intent,
        canFullScreen: Boolean
    ) {
        val launchedViaPending = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val senderOptions = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                fullScreenPending.send(this, 0, null, null, null, null, senderOptions.toBundle())
            } else {
                fullScreenPending.send()
            }
        }.isSuccess

        if (!launchedViaPending || !canFullScreen) {
            runCatching { startActivity(alarmActivityIntent) }
        }
    }

    private fun configureVolumeAndFocus(volumePercent: Int, attrs: AudioAttributes) {
        runCatching {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1)
            val inVoiceCall = audioManager.mode == AudioManager.MODE_IN_CALL ||
                audioManager.mode == AudioManager.MODE_IN_COMMUNICATION ||
                audioManager.mode == AudioManager.MODE_RINGTONE

            val targetVol = when {
                volumePercent <= 0 -> 0
                inVoiceCall -> 1 // Gentle alert during active phone call
                else -> ((volumePercent / 100f) * maxVol).roundToInt().coerceIn(1, maxVol)
            }
            runCatching {
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, targetVol, 0)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .build()
                audioFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_ALARM,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
        }
    }

    private fun triggerAlarmVibration(alarmAttrs: AudioAttributes) {
        cancelVibration()
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (!vibrator.hasVibrator()) return
            activeVibrator = vibrator

            // Repeat alarm vibration gently every ~2.5s until Adhan finishes or is stopped
            val pattern = longArrayOf(0L, 600L, 350L, 600L, 950L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val vibAttrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0), vibAttrs)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                @Suppress("DEPRECATION")
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0), alarmAttrs)
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, 0)
            }
        }
    }

    private fun cancelVibration() {
        runCatching { activeVibrator?.cancel() }
        activeVibrator = null
    }

    private fun startAdhanPlayback(
        muezzinId: String,
        audioUrl: String?,
        attrs: AudioAttributes,
        muted: Boolean = false
    ) {
        stopMediaOnly()
        cancelPrepareTimeout()
        isAsyncMediaPrepared = false
        val playerVol = if (muted) 0f else 1.0f

        val cachedFile = AdhanAudioCache.getCachedFile(this, muezzinId)
        if (cachedFile != null) {
            val startedLocal = runCatching {
                val mp = MediaPlayer().apply {
                    setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                    setAudioAttributes(attrs)
                    setVolume(playerVol, playerVol)
                    setDataSource(cachedFile.absolutePath)
                    setOnCompletionListener { completed ->
                        if (mediaPlayer === completed) {
                            stopAlarmAndService(notifyActivity = false)
                        }
                    }
                    setOnErrorListener { errored, _, _ ->
                        if (mediaPlayer === errored) {
                            AdhanAudioCache.deleteCachedFile(applicationContext, muezzinId)
                            playFallbackAlarmTone(attrs, muted)
                        }
                        true
                    }
                    prepare()
                    start()
                }
                mediaPlayer = mp
                isAsyncMediaPrepared = true
            }.isSuccess
            if (startedLocal) return
            AdhanAudioCache.deleteCachedFile(applicationContext, muezzinId)
        }

        if (!audioUrl.isNullOrBlank() && AdhanAudioCache.isNetworkConnected(this)) {
            serviceScope.launch {
                AdhanAudioCache.prefetchMuezzin(applicationContext, muezzinId, audioUrl)
            }

            val mp = MediaPlayer()
            mediaPlayer = mp

            val timeoutRunnable = Runnable {
                val alreadyPlaying = isAsyncMediaPrepared && runCatching { mp.isPlaying }.getOrDefault(false)
                if (mediaPlayer === mp && !alreadyPlaying) {
                    playFallbackAlarmTone(attrs, muted)
                }
            }
            prepareTimeoutRunnable = timeoutRunnable
            mainHandler.postDelayed(timeoutRunnable, 4500L)

            runCatching {
                mp.setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                mp.setAudioAttributes(attrs)
                mp.setVolume(playerVol, playerVol)
                mp.setDataSource(audioUrl)
                mp.setOnPreparedListener { prepared ->
                    if (mediaPlayer !== prepared) return@setOnPreparedListener
                    isAsyncMediaPrepared = true
                    cancelPrepareTimeout()
                    runCatching { prepared.start() }
                        .onFailure { playFallbackAlarmTone(attrs, muted) }
                }
                mp.setOnCompletionListener { completed ->
                    if (mediaPlayer === completed) {
                        stopAlarmAndService(notifyActivity = false)
                    }
                }
                mp.setOnErrorListener { errored, _, _ ->
                    if (mediaPlayer === errored) {
                        cancelPrepareTimeout()
                        playFallbackAlarmTone(attrs, muted)
                    }
                    true
                }
                mp.prepareAsync()
            }.onFailure {
                cancelPrepareTimeout()
                playFallbackAlarmTone(attrs, muted)
            }
        } else {
            playFallbackAlarmTone(attrs, muted)
        }
    }

    private fun playFallbackAlarmTone(attrs: AudioAttributes, muted: Boolean = false) {
        stopMediaOnly()
        cancelPrepareTimeout()
        val playerVol = if (muted) 0f else 1.0f

        val candidateUris = listOfNotNull(
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        )

        for (uri in candidateUris) {
            val started = runCatching {
                val mp = MediaPlayer().apply {
                    setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                    setAudioAttributes(attrs)
                    setVolume(playerVol, playerVol)
                    setDataSource(this@AdhanAlarmService, uri)
                    isLooping = true
                    prepare()
                    start()
                }
                mediaPlayer = mp
                isAsyncMediaPrepared = true
                val autoStop = Runnable { stopAlarmAndService(notifyActivity = false) }
                prepareTimeoutRunnable = autoStop
                mainHandler.postDelayed(autoStop, 90_000L)
            }.isSuccess
            if (started) return
        }

        // Last-resort guaranteed alarm tone using ToneGenerator on STREAM_ALARM
        if (!muted) {
            startToneGeneratorFallback()
        }
    }

    private fun startToneGeneratorFallback() {
        stopToneGeneratorFallback()
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_ALARM, 95)
            toneGenerator = tg
            var ticks = 0
            val loop = object : Runnable {
                override fun run() {
                    if (toneGenerator !== tg || ticks >= 45) {
                        stopAlarmAndService(notifyActivity = false)
                        return
                    }
                    ticks++
                    runCatching { tg.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 800) }
                    mainHandler.postDelayed(this, 1600L)
                }
            }
            toneLoopRunnable = loop
            mainHandler.post(loop)
        }.onFailure {
            // Keep service notification & vibration active for 30s before stopping
            val autoStop = Runnable { stopAlarmAndService(notifyActivity = false) }
            prepareTimeoutRunnable = autoStop
            mainHandler.postDelayed(autoStop, 30_000L)
        }
    }

    private fun stopToneGeneratorFallback() {
        toneLoopRunnable?.let { mainHandler.removeCallbacks(it) }
        toneLoopRunnable = null
        runCatching {
            toneGenerator?.stopTone()
            toneGenerator?.release()
        }
        toneGenerator = null
    }

    private fun stopAlarmAndService(notifyActivity: Boolean) {
        cancelPrepareTimeout()
        stopMediaOnly()
        cancelVibration()
        abandonAudioFocus()
        if (notifyActivity) {
            sendBroadcast(Intent(ACTION_ADHAN_STOPPED).setPackage(packageName))
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(AdhanAlarmActivity.ADHAN_NOTIFICATION_ID)
        nm.cancel(AdhanAlarmActivity.ADHAN_NOTIFICATION_ID + 10)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        releaseWakeLock()
        stopSelf()
    }

    private fun abandonAudioFocus() {
        runCatching {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
        }
    }

    private fun stopMediaOnly() {
        isAsyncMediaPrepared = false
        stopToneGeneratorFallback()
        val current = mediaPlayer
        mediaPlayer = null
        current?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching {
                mp.reset()
                mp.release()
            }
        }
    }

    private fun cancelPrepareTimeout() {
        prepareTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        prepareTimeoutRunnable = null
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ZadAlMuslim:AdhanServiceLock").apply {
            setReferenceCounted(false)
            acquire(5 * 60 * 1000L)
        }
    }

    private fun wakeScreenBriefly() {
        runCatching {
            if (screenWakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            @Suppress("DEPRECATION")
            val flags = PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                PowerManager.ACQUIRE_CAUSES_WAKEUP or
                PowerManager.ON_AFTER_RELEASE
            screenWakeLock = pm.newWakeLock(flags, "ZadAlMuslim:AdhanScreenWake").apply {
                setReferenceCounted(false)
                acquire(15_000L)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (screenWakeLock?.isHeld == true) screenWakeLock?.release()
        }
        screenWakeLock = null
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    override fun onDestroy() {
        cancelPrepareTimeout()
        stopMediaOnly()
        cancelVibration()
        abandonAudioFocus()
        serviceScope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_ADHAN = "com.example.nusuk.ACTION_START_ADHAN"
        const val ACTION_STOP_ADHAN = "com.example.nusuk.ACTION_STOP_ADHAN"
        const val ACTION_ADHAN_STOPPED = "com.example.nusuk.ACTION_ADHAN_STOPPED"

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, AdhanAlarmService::class.java))
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(AdhanAlarmActivity.ADHAN_NOTIFICATION_ID)
            nm.cancel(AdhanAlarmActivity.ADHAN_NOTIFICATION_ID + 10)
        }
    }
}
