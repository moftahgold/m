package com.example.nativealarm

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
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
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
    private var audioFocusRequest: AudioFocusRequest? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var prepareTimeoutRunnable: Runnable? = null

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
            putExtra(AdhanAlarmActivity.EXTRA_IS_TEST, false)
            putExtra(AdhanAlarmActivity.EXTRA_MANAGED_BY_SERVICE, true)
        }

        val fullScreenPending = PendingIntent.getActivity(
            this,
            3001,
            alarmActivityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopPending = PendingIntent.getService(
            this,
            3002,
            Intent(this, AdhanAlarmService::class.java).apply { action = ACTION_STOP_ADHAN },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, PermissionHelper.CHANNEL_ADHAN_ALARM)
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
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(AdhanAlarmActivity.ADHAN_NOTIFICATION_ID, notification)
            }
        }.isSuccess

        if (!foregroundStarted) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(AdhanAlarmActivity.ADHAN_NOTIFICATION_ID, notification)
        }

        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        configureVolumeAndFocus(settings.adhanVolumePercent, alarmAttrs)
        triggerAlarmVibration()
        startAdhanPlayback(muezzin.id, muezzin.audioUrl, alarmAttrs)

        // Try launching the full-screen Adhan UI directly from the active foreground service
        runCatching { startActivity(alarmActivityIntent) }

        return START_NOT_STICKY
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
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, targetVol, 0)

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

    private fun triggerAlarmVibration() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (!vibrator.hasVibrator()) return
            val pattern = longArrayOf(0L, 450L, 280L, 450L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, -1)
            }
        }
    }

    private fun startAdhanPlayback(
        muezzinId: String,
        audioUrl: String?,
        attrs: AudioAttributes
    ) {
        stopMediaOnly()
        cancelPrepareTimeout()

        val cachedFile = AdhanAudioCache.getCachedFile(this, muezzinId)
        if (cachedFile != null) {
            val startedLocal = runCatching {
                val mp = MediaPlayer().apply {
                    setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                    setAudioAttributes(attrs)
                    setDataSource(cachedFile.absolutePath)
                    setOnCompletionListener { completed ->
                        if (mediaPlayer === completed) {
                            stopAlarmAndService(notifyActivity = false)
                        }
                    }
                    setOnErrorListener { errored, _, _ ->
                        if (mediaPlayer === errored) {
                            playFallbackAlarmTone(attrs)
                        }
                        true
                    }
                    prepare()
                    start()
                }
                mediaPlayer = mp
            }.isSuccess
            if (startedLocal) return
        }

        if (!audioUrl.isNullOrBlank() && AdhanAudioCache.isNetworkConnected(this)) {
            // Prefetch in background for instant offline playback in future prayers
            serviceScope.launch {
                AdhanAudioCache.prefetchMuezzin(applicationContext, muezzinId, audioUrl)
            }

            val mp = MediaPlayer()
            mediaPlayer = mp

            val timeoutRunnable = Runnable {
                if (mediaPlayer === mp && !mp.isPlaying) {
                    playFallbackAlarmTone(attrs)
                }
            }
            prepareTimeoutRunnable = timeoutRunnable
            mainHandler.postDelayed(timeoutRunnable, 4500L)

            runCatching {
                mp.setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                mp.setAudioAttributes(attrs)
                mp.setDataSource(audioUrl)
                mp.setOnPreparedListener { prepared ->
                    if (mediaPlayer !== prepared) return@setOnPreparedListener
                    cancelPrepareTimeout()
                    prepared.start()
                }
                mp.setOnCompletionListener { completed ->
                    if (mediaPlayer === completed) {
                        stopAlarmAndService(notifyActivity = false)
                    }
                }
                mp.setOnErrorListener { errored, _, _ ->
                    if (mediaPlayer === errored) {
                        cancelPrepareTimeout()
                        playFallbackAlarmTone(attrs)
                    }
                    true
                }
                mp.prepareAsync()
            }.onFailure {
                cancelPrepareTimeout()
                playFallbackAlarmTone(attrs)
            }
        } else {
            // Offline with no cached Adhan file yet — immediately sound alarm tone with 0ms delay
            playFallbackAlarmTone(attrs)
        }
    }

    private fun playFallbackAlarmTone(attrs: AudioAttributes) {
        stopMediaOnly()
        cancelPrepareTimeout()
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: run {
                stopAlarmAndService(notifyActivity = false)
                return
            }

        runCatching {
            val mp = MediaPlayer().apply {
                setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                setAudioAttributes(attrs)
                setDataSource(this@AdhanAlarmService, uri)
                isLooping = true
                prepare()
                start()
            }
            mediaPlayer = mp
            val autoStop = Runnable { stopAlarmAndService(notifyActivity = false) }
            prepareTimeoutRunnable = autoStop
            mainHandler.postDelayed(autoStop, 90_000L)
        }.onFailure {
            stopAlarmAndService(notifyActivity = false)
        }
    }

    private fun stopAlarmAndService(notifyActivity: Boolean) {
        cancelPrepareTimeout()
        stopMediaOnly()
        abandonAudioFocus()
        if (notifyActivity) {
            sendBroadcast(Intent(ACTION_ADHAN_STOPPED).setPackage(packageName))
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(AdhanAlarmActivity.ADHAN_NOTIFICATION_ID)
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

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    override fun onDestroy() {
        cancelPrepareTimeout()
        stopMediaOnly()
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
        }
    }
}
