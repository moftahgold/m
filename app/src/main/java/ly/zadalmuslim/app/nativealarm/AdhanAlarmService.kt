package ly.zadalmuslim.app.nativealarm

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
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.AdhanAudioResolver
import ly.zadalmuslim.app.data.AdhanAudioSource
import ly.zadalmuslim.app.data.AdhanAudioValidation
import ly.zadalmuslim.app.data.AdhanManifestRepository
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.data.NusukSettingsSnapshot
import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticStatus
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.util.AdhanAudioCache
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

    private data class AdhanLogMeta(
        val id: String,
        val prayerKey: String,
        val prayerNameAr: String,
        val isTest: Boolean,
        val scheduledAtMillis: Long
    )

    private var activeLogMeta: AdhanLogMeta? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i(TAG, "AdhanAlarmService.onStartCommand: action=${intent?.action} flags=$flags startId=$startId")
        if (intent?.action == ACTION_STOP_ADHAN) {
            Log.i(TAG, "AdhanAlarmService: stopping by ACTION_STOP_ADHAN")
            stopAlarmAndService(notifyActivity = true)
            return START_NOT_STICKY
        }

        PermissionHelper.ensureNotificationChannels(this)
        acquireWakeLock()

        val prefs = NusukPreferences(this)
        val settings = prefs.load()
        val prayerName = intent?.getStringExtra(AdhanAlarmActivity.EXTRA_PRAYER_NAME) ?: "الفجر"
        val prayerKey = intent?.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY) ?: prayerName
        val muezzinId = intent?.getStringExtra(AdhanAlarmActivity.EXTRA_MUEZZIN_ID) ?: settings.muezzinId
        val cityName = intent?.getStringExtra(AdhanAlarmActivity.EXTRA_CITY_NAME) ?: settings.cityNameAr
        val isTest = intent?.getBooleanExtra(AdhanAlarmActivity.EXTRA_IS_TEST, false) ?: false
        val nowMillis = System.currentTimeMillis()
        val scheduledAt = intent?.getLongExtra(AlarmScheduler.EXTRA_SCHEDULED_AT_MILLIS, 0L)
            ?.takeIf { it > 0L } ?: nowMillis
        val logId = intent?.getStringExtra(AlarmScheduler.EXTRA_LOG_ID)?.takeIf { it.isNotBlank() }
            ?: "svc_${prayerKey}_${nowMillis}"
        activeLogMeta = AdhanLogMeta(
            id = logId,
            prayerKey = prayerKey,
            prayerNameAr = prayerName,
            isTest = isTest,
            scheduledAtMillis = scheduledAt
        )
        val muezzin = AdhanManifestRepository.findMuezzin(this, muezzinId)
            ?: AdhanManifestRepository.getDefaultMuezzin(this)
        Log.i(TAG, "AdhanAlarmService: prayer=$prayerKey($prayerName) muezzin=${muezzin.id}(${muezzin.nameAr}) vol=${settings.adhanVolumePercent}% isTest=$isTest")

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
            runCatching { nm.canUseFullScreenIntent() }
                .onFailure { err -> Log.w(TAG, "AdhanAlarmService: canUseFullScreenIntent failed", err) }
                .getOrDefault(true)
        } else {
            true
        }

        val primaryNotification = NotificationCompat.Builder(this, PermissionHelper.CHANNEL_ADHAN_ALARM)
            .setSmallIcon(R.drawable.ic_stat_mosque)
            .setContentTitle(getString(R.string.alarm_adhan_title, prayerName))
            .setContentText("${muezzin.nameAr} • $cityName")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPending, true)
            .setContentIntent(fullScreenPending)
            .setDeleteIntent(stopPending)
            .addAction(0, getString(R.string.adhan_alarm_stop), stopPending)
            .build()

        val notificationsAllowed = runCatching {
            NotificationManagerCompat.from(this).areNotificationsEnabled()
        }.onFailure { err ->
            Log.w(TAG, "AdhanAlarmService: areNotificationsEnabled check failed", err)
        }.getOrDefault(true)
        if (!notificationsAllowed) {
            Log.w(TAG, "AdhanAlarmService: POST_NOTIFICATIONS disabled — continuing foreground audio playback without visible alert")
        }

        val foregroundResult = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    AdhanAlarmActivity.ADHAN_NOTIFICATION_ID,
                    primaryNotification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(AdhanAlarmActivity.ADHAN_NOTIFICATION_ID, primaryNotification)
            }
        }.onSuccess {
            Log.i(TAG, "AdhanAlarmService: startForeground succeeded (notificationsAllowed=$notificationsAllowed)")
        }.onFailure { err ->
            Log.e(TAG, "AdhanAlarmService: startForeground failed — audio playback NOT started and not guaranteed (notificationsAllowed=$notificationsAllowed)", err)
        }
        val foregroundStarted = foregroundResult.isSuccess

        if (!foregroundStarted) {
            val fgErr = buildString {
                append(
                    foregroundResult.exceptionOrNull()?.let { err ->
                        getString(
                            R.string.service_fgs_failed_error,
                            err.javaClass.simpleName,
                            err.message ?: getString(R.string.error_no_details)
                        )
                    } ?: getString(R.string.service_fgs_failed_generic)
                )
                if (!notificationsAllowed) append(" " + getString(R.string.service_fgs_failed_no_notif))
            }
            recordAudioOutcome(
                audioStatus = getString(R.string.service_fgs_failed_status),
                error = fgErr
            )

            // Post audible fallback notification and exit service immediately so Android never throws ForegroundServiceDidNotStartInTimeException
            val fallbackNotification = NotificationCompat.Builder(this, PermissionHelper.CHANNEL_ADHAN_FALLBACK)
                .setSmallIcon(R.drawable.ic_stat_mosque)
                .setContentTitle(getString(R.string.alarm_adhan_title, prayerName))
                .setContentText("${muezzin.nameAr} • $cityName")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setFullScreenIntent(fullScreenPending, true)
                .setContentIntent(fullScreenPending)
                .build()
            runCatching { nm.notify(AdhanAlarmActivity.ADHAN_NOTIFICATION_ID, fallbackNotification) }
                .onFailure { err -> Log.e(TAG, "AdhanAlarmService: emergency nm.notify failed", err) }
            wakeScreenBriefly()
            launchFullScreenAlarmUi(fullScreenPending, alarmActivityIntent.apply {
                putExtra(AdhanAlarmActivity.EXTRA_MANAGED_BY_SERVICE, false)
            }, canFullScreen)
            releaseWakeLock()
            stopSelf()
            return START_NOT_STICKY
        }

        // Suppress audio playback during an active phone call so audio focus cannot drop the Adhan silently
        val audioManagerForCall = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val isActiveCall = audioManagerForCall.mode == AudioManager.MODE_IN_CALL ||
            audioManagerForCall.mode == AudioManager.MODE_IN_COMMUNICATION
        if (isActiveCall && !isTest) {
            val inCallNotif = NotificationCompat.Builder(this, PermissionHelper.CHANNEL_ADHAN_ALARM)
                .setSmallIcon(R.drawable.ic_stat_mosque)
                .setContentTitle(getString(R.string.adhan_in_call_notif_title, prayerName))
                .setContentText(getString(R.string.adhan_in_call_notif_body, prayerName))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(fullScreenPending)
                .build()
            runCatching { nm.notify(AdhanAlarmActivity.ADHAN_NOTIFICATION_ID + 1, inCallNotif) }
                .onFailure { err -> Log.w(TAG, "AdhanAlarmService: in-call notification failed", err) }
            recordAudioOutcome(
                audioStatus = getString(R.string.adhan_in_call_notif_title, prayerName),
                error = "ACTIVE_CALL"
            )
            releaseWakeLock()
            stopSelf()
            return START_NOT_STICKY
        }

        val useMusicStream = settings.adhanAudioStream == NusukSettingsSnapshot.AUDIO_STREAM_MUSIC
        val activeStreamType = if (useMusicStream) AudioManager.STREAM_MUSIC else AudioManager.STREAM_ALARM
        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(if (useMusicStream) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val parsedPrayerKey = PrayerKey.entries.firstOrNull {
            it.name.equals(prayerKey, ignoreCase = true) ||
                it.apiKey.equals(prayerKey, ignoreCase = true) ||
                it.nameAr == prayerName
        }

        try {
            // Stop any active muezzin preview before taking audio focus for the real Adhan.
            ly.zadalmuslim.app.util.AdhanPreviewPlayer.stopActiveInstance()
            configureVolumeAndFocus(settings.adhanVolumePercent, alarmAttrs, activeStreamType)
            triggerAlarmVibration(alarmAttrs)
            startAdhanPlayback(
                muezzinId = muezzin.id,
                muezzinNameAr = muezzin.nameAr,
                expectedSizeBytes = muezzin.sizeBytes,
                expectedSha256 = muezzin.sha256,
                attrs = alarmAttrs,
                streamType = activeStreamType,
                prayerKey = parsedPrayerKey,
                muted = settings.adhanVolumePercent <= 0
            )

            // Ensure screen physically turns on and try bringing AdhanAlarmActivity to foreground
            wakeScreenBriefly()
            launchFullScreenAlarmUi(fullScreenPending, alarmActivityIntent, canFullScreen)
        } catch (err: Exception) {
            Log.e(TAG, "AdhanAlarmService: unexpected error during alarm start", err)
            stopMediaOnly()
            releaseWakeLock()
            stopSelf()
        }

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
        }.onFailure { err ->
            Log.w(TAG, "AdhanAlarmService: fullScreenPending.send failed", err)
        }.isSuccess

        if (!launchedViaPending || !canFullScreen) {
            runCatching { startActivity(alarmActivityIntent) }
                .onFailure { err -> Log.w(TAG, "AdhanAlarmService: startActivity(AdhanAlarmActivity) failed", err) }
        }
    }

    private fun configureVolumeAndFocus(
        volumePercent: Int,
        attrs: AudioAttributes,
        streamType: Int = AudioManager.STREAM_ALARM
    ) {
        runCatching {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxVol = audioManager.getStreamMaxVolume(streamType).coerceAtLeast(1)
            val inVoiceCall = audioManager.mode == AudioManager.MODE_IN_CALL ||
                audioManager.mode == AudioManager.MODE_IN_COMMUNICATION ||
                audioManager.mode == AudioManager.MODE_RINGTONE

            val targetVol = when {
                volumePercent <= 0 -> 0
                inVoiceCall -> 1 // Gentle alert during active phone call
                else -> ((volumePercent / 100f) * maxVol).roundToInt().coerceIn(1, maxVol)
            }
            runCatching {
                audioManager.setStreamVolume(streamType, targetVol, 0)
            }.onFailure { err ->
                Log.w(TAG, "AdhanAlarmService: setStreamVolume failed stream=$streamType target=$targetVol/$maxVol", err)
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
                    streamType,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
        }.onFailure { err ->
            Log.w(TAG, "AdhanAlarmService: configureVolumeAndFocus failed", err)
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
        }.onFailure { err ->
            Log.w(TAG, "AdhanAlarmService: triggerAlarmVibration failed", err)
        }
    }

    private fun cancelVibration() {
        runCatching { activeVibrator?.cancel() }
            .onFailure { err -> Log.w(TAG, "AdhanAlarmService: cancelVibration failed", err) }
        activeVibrator = null
    }

    private fun recordAudioOutcome(audioStatus: String?, error: String? = null) {
        val meta = activeLogMeta ?: return
        runCatching {
            NusukPreferences(this).recordAdhanAudioOutcome(
                id = meta.id,
                prayerKey = meta.prayerKey,
                prayerNameAr = meta.prayerNameAr,
                isTest = meta.isTest,
                scheduledAtMillis = meta.scheduledAtMillis,
                audioStatus = audioStatus,
                error = error
            )
        }.onFailure { err ->
            Log.w(TAG, "AdhanAlarmService: recordAudioOutcome failed", err)
        }
    }

    private fun startAdhanPlayback(
        muezzinId: String,
        muezzinNameAr: String,
        expectedSizeBytes: Long,
        expectedSha256: String,
        attrs: AudioAttributes,
        streamType: Int = AudioManager.STREAM_ALARM,
        prayerKey: PrayerKey? = null,
        muted: Boolean = false
    ) {
        stopMediaOnly()
        cancelPrepareTimeout()
        isAsyncMediaPrepared = false
        val playerVol = if (muted) 0f else 1.0f

        val requestedInfo = AdhanManifestRepository.findMuezzin(this, muezzinId)
        val outOfScope = requestedInfo != null &&
            !requestedInfo.isBundled &&
            !requestedInfo.isDefault &&
            !requestedInfo.supportsPrayer(prayerKey)
        val isBuiltInDefault = AdhanManifestRepository.isBundledEntry(requestedInfo) ||
            AdhanManifestRepository.isBuiltInDefaultId(muezzinId)
        val validation = if (isBuiltInDefault || outOfScope) {
            null
        } else {
            AdhanAudioCache.validateCachedFile(
                context = this,
                muezzinId = muezzinId,
                expectedSizeBytes = expectedSizeBytes,
                expectedSha256 = expectedSha256
            )
        }
        val cachedFile = if (outOfScope) null else validation?.file
        val expectedPath = if (isBuiltInDefault) {
            "local:$muezzinId"
        } else {
            AdhanAudioCache.getTargetFile(this, muezzinId).absolutePath
        }

        if (cachedFile != null) {
            Log.i(
                TAG,
                "AdhanAlarmService: playback source=local_offline muezzin='$muezzinNameAr'($muezzinId) path=${cachedFile.absolutePath} size=${cachedFile.length()}B muted=$muted"
            )
            var allocatedMp: MediaPlayer? = null
            val startedResult = runCatching {
                val mp = MediaPlayer().also { allocatedMp = it }.apply {
                    setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                    setAudioAttributes(attrs)
                    setVolume(playerVol, playerVol)
                    setDataSource(cachedFile.absolutePath)
                    setOnCompletionListener { completed ->
                        if (mediaPlayer === completed) {
                            stopAlarmAndService(notifyActivity = false)
                        }
                    }
                    setOnErrorListener { errored, what, extra ->
                        Log.w(
                            TAG,
                            "AdhanAlarmService: local_offline playback error muezzin='$muezzinNameAr' path=${cachedFile.absolutePath} code=$what/$extra — switching to default fallback"
                        )
                        if (mediaPlayer === errored) {
                            playFallbackAlarmTone(
                                attrs = attrs,
                                muted = muted,
                                reason = "المؤذن: $muezzinNameAr | المسار: ${cachedFile.absolutePath} | خطأ تشغيل محلي ($what/$extra) — تحويل للصوت الافتراضي",
                                preferRawDefault = true,
                                chainPrefix = "local:$muezzinId(PLAYBACK_ERROR $what/$extra)"
                            )
                        }
                        true
                    }
                    prepare()
                    start()
                }
                mediaPlayer = mp
                isAsyncMediaPrepared = true
            }.onFailure { err ->
                allocatedMp?.let { failed ->
                    runCatching { failed.reset() }
                    runCatching { failed.release() }
                }
                Log.w(
                    TAG,
                    "AdhanAlarmService: local_offline prepare/start failed muezzin='$muezzinNameAr' path=${cachedFile.absolutePath}",
                    err
                )
            }
            if (startedResult.isSuccess) {
                recordAudioOutcome(
                    audioStatus = if (muted) {
                        getString(R.string.service_audio_started_local_muted, muezzinNameAr)
                    } else {
                        getString(R.string.service_audio_started_local, muezzinNameAr, cachedFile.name)
                    },
                    error = null
                )
                return
            }
            val cacheErr = startedResult.exceptionOrNull()?.let {
                "المؤذن: $muezzinNameAr | المسار: ${cachedFile.absolutePath} | تعذّر تشغيل الملف المحلي: ${it.message}"
            }
            playFallbackAlarmTone(
                attrs = attrs,
                muted = muted,
                reason = cacheErr,
                preferRawDefault = true,
                chainPrefix = "local:$muezzinId(PREPARE_ERROR)"
            )
            return
        }

        // Strictly offline policy: never stream over network or start a download at Adhan time.
        val failureCode = when {
            outOfScope -> AdhanDiagnosticStatus.FALLBACK_OUT_OF_SCOPE.code
            else -> validation?.failure?.name ?: "BUILT_IN_DEFAULT"
        }
        val failureDetail = if (outOfScope) {
            getString(R.string.adhan_fb_out_of_scope)
        } else {
            validation?.detail.orEmpty()
        }
        val preferRawDefault = muezzinId != AdhanManifestRepository.LEGACY_SYSTEM_ALARM_ID
        val fallbackReason = if (isBuiltInDefault) {
            null
        } else {
            "muezzin=$muezzinNameAr | code=$failureCode ($failureDetail) | path=$expectedPath"
        }
        val chainPrefix = if (isBuiltInDefault) {
            muezzinId
        } else {
            "local:$muezzinId($failureCode)"
        }
        Log.i(
            TAG,
            "AdhanAlarmService: playback source=default_fallback muezzin='$muezzinNameAr'($muezzinId) failure=$failureCode detail='$failureDetail' expectedPath=$expectedPath muted=$muted stream=$streamType (no network calls at Adhan time)"
        )
        playFallbackAlarmTone(
            attrs = attrs,
            muted = muted,
            reason = fallbackReason,
            preferRawDefault = preferRawDefault,
            chainPrefix = chainPrefix,
            streamType = streamType,
            prayerKey = prayerKey,
            requestedMuezzinId = muezzinId
        )
    }

    private fun ensureAudibleAlarmStream(
        muted: Boolean,
        streamType: Int = AudioManager.STREAM_ALARM
    ): Pair<Int, Int> {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxVol = audioManager.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val inVoiceCall = audioManager.mode == AudioManager.MODE_IN_CALL ||
            audioManager.mode == AudioManager.MODE_IN_COMMUNICATION ||
            audioManager.mode == AudioManager.MODE_RINGTONE
        val currentVol = runCatching {
            audioManager.getStreamVolume(streamType)
        }.onFailure { err ->
            Log.w(TAG, "AdhanAlarmService: getStreamVolume failed stream=$streamType", err)
        }.getOrDefault(0)

        if (!muted && currentVol <= 0) {
            val safeFallbackVol = if (inVoiceCall) 1 else (maxVol * 0.7f).roundToInt().coerceIn(1, maxVol)
            runCatching {
                audioManager.setStreamVolume(streamType, safeFallbackVol, 0)
            }.onFailure { err ->
                Log.w(TAG, "AdhanAlarmService: ensureAudibleAlarmStream failed stream=$streamType vol=$safeFallbackVol", err)
            }
            val updated = runCatching { audioManager.getStreamVolume(streamType) }
                .getOrDefault(safeFallbackVol)
            Log.i(TAG, "AdhanAlarmService: stream=$streamType raised from 0 to $updated/$maxVol (inCall=$inVoiceCall)")
            return updated to maxVol
        }
        return currentVol to maxVol
    }

    private fun playFallbackAlarmTone(
        attrs: AudioAttributes,
        muted: Boolean = false,
        reason: String? = null,
        preferRawDefault: Boolean = true,
        chainPrefix: String = "",
        streamType: Int = AudioManager.STREAM_ALARM,
        prayerKey: PrayerKey? = null,
        requestedMuezzinId: String? = null
    ) {
        stopMediaOnly()
        cancelPrepareTimeout()
        val playerVol = if (muted) 0f else 1.0f
        val (streamVol, maxVol) = ensureAudibleAlarmStream(muted, streamType)
        Log.i(
            TAG,
            "AdhanAlarmService: playFallbackAlarmTone stream=$streamType vol=$streamVol/$maxVol muted=$muted reason=$reason preferRaw=$preferRawDefault requested=$requestedMuezzinId"
        )

        val bundledCandidates = if (preferRawDefault) {
            buildList<Pair<String, Int>> {
                val addedIds = mutableSetOf<String>()
                // Try the explicitly requested bundled muezzin first (if available and valid for prayer scope).
                val reqId = requestedMuezzinId?.takeIf { it.isNotBlank() }
                if (reqId != null && reqId != AdhanManifestRepository.LEGACY_SYSTEM_ALARM_ID) {
                    val reqInfo = AdhanManifestRepository.findMuezzin(this@AdhanAlarmService, reqId)
                    if (reqInfo != null && AdhanManifestRepository.isBundledEntry(reqInfo) && reqInfo.supportsPrayer(prayerKey)) {
                        val reqResId = AdhanManifestRepository.resolveBundledRawResId(this@AdhanAlarmService, reqId)
                        if (reqResId != 0 && addedIds.add(reqId)) {
                            add(reqId to reqResId)
                        }
                    }
                }
                // Then manifest-driven available bundled sounds ordered by prayer scope match (FAJR_ONLY first for Fajr, then ALL).
                AdhanManifestRepository.getAvailableBundledMuezzins(this@AdhanAlarmService, prayerKey)
                    .forEach { (info, resId) ->
                        if (addedIds.add(info.id)) {
                            add(info.id to resId)
                        }
                    }
            }
        } else {
            emptyList()
        }
        val anyRawFound = bundledCandidates.isNotEmpty()
        val candidateUris = buildList {
            bundledCandidates.forEach { (id, resId) ->
                add("raw:$id" to android.net.Uri.parse("android.resource://$packageName/$resId"))
            }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let {
                add("system_alarm" to it)
            }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.let {
                add("system_ringtone" to it)
            }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let {
                add("system_notification" to it)
            }
        }

        val traversedChain = mutableListOf<String>()
        if (chainPrefix.isNotBlank()) traversedChain.add(chainPrefix)
        if (preferRawDefault && !anyRawFound) {
            traversedChain.add("raw:adhan_default(MISSING)")
        }

        var lastUriError: String? = reason
        for ((sourceLabel, uri) in candidateUris) {
            val isBundledRaw = sourceLabel.startsWith("raw:")
            var allocatedMp: MediaPlayer? = null
            val res = runCatching {
                val mp = MediaPlayer().also { allocatedMp = it }.apply {
                    setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                    setAudioAttributes(attrs)
                    setVolume(playerVol, playerVol)
                    setDataSource(this@AdhanAlarmService, uri)
                    isLooping = !isBundledRaw
                    if (isBundledRaw) {
                        setOnCompletionListener { completed ->
                            if (mediaPlayer === completed) {
                                stopAlarmAndService(notifyActivity = true)
                            }
                        }
                    }
                    prepare()
                    start()
                }
                mediaPlayer = mp
                isAsyncMediaPrepared = true
                val autoStop = Runnable { stopAlarmAndService(notifyActivity = false) }
                prepareTimeoutRunnable = autoStop
                mainHandler.postDelayed(autoStop, if (isBundledRaw) 260_000L else 90_000L)
            }
            if (res.isSuccess) {
                traversedChain.add(sourceLabel)
                val chainSummary = traversedChain.joinToString(" → ")
                Log.i(
                    TAG,
                    "AdhanAlarmService: fallback tone started chain=[$chainSummary] stream=$streamType vol=$streamVol/$maxVol muted=$muted reason=$reason"
                )
                val statusLabel = when {
                    muted -> getString(R.string.service_audio_started_muted, sourceLabel)
                    isBundledRaw -> getString(R.string.service_audio_started_default_adhan, streamVol, maxVol)
                    else -> getString(R.string.service_audio_started_fallback_alarm, sourceLabel, streamVol, maxVol)
                } + if (traversedChain.size > 1) " [$chainSummary]" else ""
                recordAudioOutcome(
                    audioStatus = statusLabel,
                    error = reason
                )
                return
            } else {
                traversedChain.add("$sourceLabel(ERR)")
                allocatedMp?.let { failed ->
                    runCatching { failed.reset() }
                    runCatching { failed.release() }
                }
                val err = res.exceptionOrNull()
                Log.w(TAG, "AdhanAlarmService: fallback candidate source=$sourceLabel failed", err)
                lastUriError = err?.let { "${reason ?: ""} | ${it.message}".trim(' ', '|') }
                    ?: lastUriError
            }
        }

        // Last-resort guaranteed alarm tone using ToneGenerator on STREAM_ALARM
        if (!muted) {
            startToneGeneratorFallback(lastUriError, streamVol, maxVol)
        } else {
            Log.i(TAG, "AdhanAlarmService: playback path=muted (0%)")
            recordAudioOutcome(audioStatus = getString(R.string.service_audio_muted), error = lastUriError)
        }
    }

    private fun startToneGeneratorFallback(
        priorError: String? = null,
        streamVol: Int = 1,
        maxVol: Int = 7
    ) {
        stopToneGeneratorFallback()
        Log.i(
            TAG,
            "AdhanAlarmService: playback path=tone_generator stream=STREAM_ALARM vol=$streamVol/$maxVol priorError=$priorError"
        )
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_ALARM, 100)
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
                        .onFailure { err -> Log.w(TAG, "AdhanAlarmService: ToneGenerator.startTone failed", err) }
                    mainHandler.postDelayed(this, 1600L)
                }
            }
            toneLoopRunnable = loop
            mainHandler.post(loop)
            recordAudioOutcome(
                audioStatus = getString(R.string.service_audio_started_emergency, streamVol, maxVol),
                error = priorError
            )
        }.onFailure { err ->
            Log.e(TAG, "AdhanAlarmService: ToneGenerator fallback failed", err)
            recordAudioOutcome(
                audioStatus = getString(R.string.service_audio_failed),
                error = listOfNotNull(priorError, "ToneGenerator: ${err.message}").joinToString(" | ")
            )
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
        }.onFailure { err ->
            Log.w(TAG, "AdhanAlarmService: stopToneGeneratorFallback failed", err)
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
        }.onFailure { err ->
            Log.w(TAG, "AdhanAlarmService: abandonAudioFocus failed", err)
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
            }.onFailure { err ->
                Log.w(TAG, "AdhanAlarmService: mediaPlayer.stop failed", err)
            }
            runCatching {
                mp.reset()
                mp.release()
            }.onFailure { err ->
                Log.w(TAG, "AdhanAlarmService: mediaPlayer.release failed", err)
            }
        }
    }

    private fun cancelPrepareTimeout() {
        prepareTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        prepareTimeoutRunnable = null
    }

    private fun acquireWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ZadAlMuslim:AdhanServiceLock").apply {
                setReferenceCounted(false)
                acquire(5 * 60 * 1000L)
            }
        }.onFailure { err ->
            Log.w(TAG, "AdhanAlarmService: acquireWakeLock failed", err)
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
        }.onFailure { err ->
            Log.w(TAG, "AdhanAlarmService: wakeScreenBriefly failed", err)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (screenWakeLock?.isHeld == true) screenWakeLock?.release()
        }.onFailure { err ->
            Log.w(TAG, "AdhanAlarmService: screenWakeLock release failed", err)
        }
        screenWakeLock = null
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }.onFailure { err ->
            Log.w(TAG, "AdhanAlarmService: wakeLock release failed", err)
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
        private const val TAG = "ZadAlarm"
        const val ACTION_START_ADHAN = "ly.zadalmuslim.app.ACTION_START_ADHAN"
        const val ACTION_STOP_ADHAN = "ly.zadalmuslim.app.ACTION_STOP_ADHAN"
        const val ACTION_ADHAN_STOPPED = "ly.zadalmuslim.app.ACTION_ADHAN_STOPPED"

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, AdhanAlarmService::class.java))
            }.onFailure { err ->
                Log.w(TAG, "AdhanAlarmService.stop failed", err)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(AdhanAlarmActivity.ADHAN_NOTIFICATION_ID)
            nm.cancel(AdhanAlarmActivity.ADHAN_NOTIFICATION_ID + 10)
        }
    }
}
