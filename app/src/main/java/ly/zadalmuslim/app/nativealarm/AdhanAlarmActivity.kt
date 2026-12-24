package ly.zadalmuslim.app.nativealarm

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ly.zadalmuslim.app.MainActivity
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.model.AppThemePreset
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.ui.components.IslamicPatternCanvas
import ly.zadalmuslim.app.ui.theme.AmiriFontFamily
import ly.zadalmuslim.app.ui.theme.NusukTheme
import ly.zadalmuslim.app.util.AdhanAudioCache
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

class AdhanAlarmActivity : ComponentActivity() {

    private var mediaPlayer: MediaPlayer? = null
    private lateinit var audioManager: AudioManager
    private var targetStreamType: Int = AudioManager.STREAM_ALARM
    private var targetAudioUsage: Int = AudioAttributes.USAGE_ALARM
    private var maxAlarmVolume: Int = 7
    private var managedByService: Boolean = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var prepareTimeoutRunnable: Runnable? = null
    private var isAsyncMediaPrepared: Boolean = false

    private val adhanStoppedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AdhanAlarmService.ACTION_ADHAN_STOPPED) {
                finish()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureLockScreenWindow()

        ContextCompat.registerReceiver(
            this,
            adhanStoppedReceiver,
            IntentFilter(AdhanAlarmService.ACTION_ADHAN_STOPPED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val prefs = NusukPreferences(this)
        val settings = prefs.load()
        val useMusicStream = settings.adhanAudioStream == ly.zadalmuslim.app.data.NusukSettingsSnapshot.AUDIO_STREAM_MUSIC
        targetStreamType = if (useMusicStream) AudioManager.STREAM_MUSIC else AudioManager.STREAM_ALARM
        targetAudioUsage = if (useMusicStream) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_ALARM

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        maxAlarmVolume = audioManager.getStreamMaxVolume(targetStreamType).coerceAtLeast(1)

        val prayerName = intent.getStringExtra(EXTRA_PRAYER_NAME) ?: getString(R.string.default_prayer_fajr)
        val muezzinId = intent.getStringExtra(EXTRA_MUEZZIN_ID) ?: settings.muezzinId
        val cityName = intent.getStringExtra(EXTRA_CITY_NAME) ?: settings.cityNameAr
        val isTest = intent.getBooleanExtra(EXTRA_IS_TEST, false)
        managedByService = intent.getBooleanExtra(EXTRA_MANAGED_BY_SERVICE, false)
        val muezzin = ly.zadalmuslim.app.data.AdhanManifestRepository.findMuezzin(this, muezzinId)
            ?: ly.zadalmuslim.app.data.AdhanManifestRepository.getDefaultMuezzin(this)

        val inVoiceCall = audioManager.mode == AudioManager.MODE_IN_CALL ||
            audioManager.mode == AudioManager.MODE_IN_COMMUNICATION ||
            audioManager.mode == AudioManager.MODE_RINGTONE

        // Preserve service-configured alarm volume (e.g. gentle in-call alert) when managed by service
        val targetVol = if (managedByService) {
            runCatching {
                audioManager.getStreamVolume(targetStreamType).coerceIn(0, maxAlarmVolume)
            }.onFailure { err ->
                Log.w(TAG, "AdhanAlarmActivity: getStreamVolume failed", err)
            }.getOrDefault(((settings.adhanVolumePercent / 100f) * maxAlarmVolume).roundToInt().coerceIn(0, maxAlarmVolume))
        } else {
            val computed = when {
                settings.adhanVolumePercent <= 0 -> 0
                inVoiceCall -> 1
                else -> ((settings.adhanVolumePercent / 100f) * maxAlarmVolume).roundToInt().coerceIn(1, maxAlarmVolume)
            }
            runCatching {
                audioManager.setStreamVolume(targetStreamType, computed, 0)
            }.onFailure { err ->
                Log.w(TAG, "AdhanAlarmActivity: setStreamVolume failed computed=$computed", err)
            }
            computed
        }

        if (!managedByService) {
            AdhanAlarmService.stop(this)
            startAdhanAudio(
                muezzinId = muezzin.id,
                muezzinNameAr = muezzin.nameAr,
                expectedSizeBytes = muezzin.sizeBytes,
                expectedSha256 = muezzin.sha256,
                muted = settings.adhanVolumePercent <= 0
            )
        }

        setContent {
            val preset = AppThemePreset.fromId(settings.themePresetId)
            val pattern = IslamicPatternStyle.fromId(settings.patternStyleId)

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                NusukTheme(preset = preset, darkTheme = true) {
                    AdhanAlarmScreen(
                        prayerName = prayerName,
                        muezzinName = muezzin.nameAr,
                        cityName = cityName,
                        isTest = isTest,
                        pattern = pattern,
                        initialVolumeFraction = targetVol.toFloat() / maxAlarmVolume.toFloat(),
                        onVolumeChanged = { fraction ->
                            val newVol = (fraction * maxAlarmVolume).roundToInt().coerceIn(0, maxAlarmVolume)
                            runCatching {
                                audioManager.setStreamVolume(targetStreamType, newVol, 0)
                            }.onFailure { err ->
                                Log.w(TAG, "AdhanAlarmActivity: slider setStreamVolume failed newVol=$newVol", err)
                            }
                            prefs.update { it.copy(adhanVolumePercent = (fraction * 100).roundToInt()) }
                        },
                        onStop = {
                            stopAndFinish()
                        },
                        onOpenApp = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                                runCatching {
                                    val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                                    keyguardManager.requestDismissKeyguard(this, null)
                                }.onFailure { err ->
                                    Log.w(TAG, "AdhanAlarmActivity: requestDismissKeyguard failed", err)
                                }
                            }
                            stopAndFinish()
                            startActivity(
                                Intent(this, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                }
                            )
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }

    private fun configureLockScreenWindow() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }

    private fun startAdhanAudio(
        muezzinId: String,
        muezzinNameAr: String,
        expectedSizeBytes: Long,
        expectedSha256: String,
        muted: Boolean = false
    ) {
        stopAudioOnly()
        cancelPrepareTimeout()
        isAsyncMediaPrepared = false
        val playerVol = if (muted) 0f else 1.0f
        val attrs = AudioAttributes.Builder()
            .setUsage(targetAudioUsage)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val isBuiltInDefault = ly.zadalmuslim.app.data.AdhanManifestRepository.isBuiltInDefaultId(muezzinId)
        val validation = if (isBuiltInDefault) {
            null
        } else {
            AdhanAudioCache.validateCachedFile(
                context = this,
                muezzinId = muezzinId,
                expectedSizeBytes = expectedSizeBytes,
                expectedSha256 = expectedSha256
            )
        }
        val cachedFile = validation?.file
        if (cachedFile != null) {
            Log.i(TAG, "AdhanAlarmActivity: playback source=local_offline muezzin='$muezzinNameAr'($muezzinId) path=${cachedFile.absolutePath} muted=$muted")
            var allocatedMp: MediaPlayer? = null
            val startedLocal = runCatching {
                val mp = MediaPlayer().also { allocatedMp = it }.apply {
                    setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                    setAudioAttributes(attrs)
                    setVolume(playerVol, playerVol)
                    setDataSource(cachedFile.absolutePath)
                    setOnErrorListener { errored, what, extra ->
                        Log.w(TAG, "AdhanAlarmActivity: local_offline playback error $what/$extra — switching to fallback")
                        if (mediaPlayer === errored) {
                            playFallbackAlarmTone(attrs, playerVol)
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
                Log.w(TAG, "AdhanAlarmActivity: local_offline start failed muezzin='$muezzinNameAr' path=${cachedFile.absolutePath}", err)
            }.isSuccess
            if (startedLocal) return
        }

        // Strictly offline policy: never stream from network at Adhan time.
        Log.i(
            TAG,
            "AdhanAlarmActivity: playback source=default_fallback muezzin='$muezzinNameAr'($muezzinId) failure=${validation?.failure ?: "BUILT_IN_DEFAULT"} detail='${validation?.detail.orEmpty()}' muted=$muted"
        )
        playFallbackAlarmTone(
            attrs = attrs,
            playerVol = playerVol,
            preferRawDefault = muezzinId != ly.zadalmuslim.app.data.AdhanManifestRepository.LEGACY_SYSTEM_ALARM_ID
        )
    }

    private fun playFallbackAlarmTone(
        attrs: AudioAttributes,
        playerVol: Float = 1.0f,
        preferRawDefault: Boolean = true
    ) {
        stopAudioOnly()
        cancelPrepareTimeout()
        val currentVol = runCatching { audioManager.getStreamVolume(targetStreamType) }
            .getOrDefault(0)
        if (playerVol > 0f && currentVol <= 0) {
            runCatching {
                audioManager.setStreamVolume(targetStreamType, 1.coerceAtMost(maxAlarmVolume), 0)
            }.onFailure { err ->
                Log.w(TAG, "AdhanAlarmActivity: raising target audio stream failed", err)
            }
        }
        val candidates = buildList {
            if (preferRawDefault) {
                val addedIds = mutableSetOf<String>()
                val reqId = intent.getStringExtra(EXTRA_MUEZZIN_ID)?.takeIf { it.isNotBlank() }
                if (reqId != null && reqId != ly.zadalmuslim.app.data.AdhanManifestRepository.LEGACY_SYSTEM_ALARM_ID) {
                    val reqResId = ly.zadalmuslim.app.data.AdhanManifestRepository.resolveBundledRawResId(this@AdhanAlarmActivity, reqId)
                    if (reqResId != 0 && addedIds.add(reqId)) {
                        add("raw:$reqId" to android.net.Uri.parse("android.resource://$packageName/$reqResId"))
                    }
                }
                val prayerKey = intent.getStringExtra(AlarmScheduler.EXTRA_PRAYER_KEY)?.let { raw ->
                    ly.zadalmuslim.app.model.PrayerKey.entries.firstOrNull {
                        it.name.equals(raw, ignoreCase = true) ||
                            it.apiKey.equals(raw, ignoreCase = true) ||
                            it.nameAr == raw
                    }
                }
                ly.zadalmuslim.app.data.AdhanManifestRepository
                    .getAvailableBundledMuezzins(this@AdhanAlarmActivity, prayerKey)
                    .forEach { (info, resId) ->
                        if (addedIds.add(info.id)) {
                            add("raw:${info.id}" to android.net.Uri.parse("android.resource://$packageName/$resId"))
                        }
                    }
            }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let { add("system_alarm" to it) }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.let { add("system_ringtone" to it) }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let { add("system_notification" to it) }
        }
        for ((label, uri) in candidates) {
            val isBundledRaw = label.startsWith("raw:")
            var allocatedMp: MediaPlayer? = null
            val ok = runCatching {
                val mp = MediaPlayer().also { allocatedMp = it }.apply {
                    setAudioAttributes(attrs)
                    setVolume(playerVol, playerVol)
                    setDataSource(this@AdhanAlarmActivity, uri)
                    isLooping = !isBundledRaw
                    if (isBundledRaw) {
                        setOnCompletionListener { completed ->
                            if (mediaPlayer === completed) {
                                stopAndFinish()
                            }
                        }
                    }
                    prepare()
                    start()
                }
                mediaPlayer = mp
                isAsyncMediaPrepared = true
                Log.i(TAG, "AdhanAlarmActivity: fallback started source=$label stream=$targetStreamType vol=$currentVol/$maxAlarmVolume")
            }.onFailure { err ->
                allocatedMp?.let { failed ->
                    runCatching { failed.reset() }
                    runCatching { failed.release() }
                }
                Log.w(TAG, "AdhanAlarmActivity: fallback candidate $label failed", err)
            }.isSuccess
            if (ok) return
        }
        Log.e(TAG, "AdhanAlarmActivity: all fallback alarm ringtone candidates failed")
    }

    private fun stopAudioOnly() {
        isAsyncMediaPrepared = false
        cancelPrepareTimeout()
        val current = mediaPlayer
        mediaPlayer = null
        current?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
            }.onFailure { err ->
                Log.w(TAG, "AdhanAlarmActivity: mp.stop failed", err)
            }
            runCatching {
                mp.reset()
                mp.release()
            }.onFailure { err ->
                Log.w(TAG, "AdhanAlarmActivity: mp.release failed", err)
            }
        }
    }

    private fun cancelPrepareTimeout() {
        prepareTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        prepareTimeoutRunnable = null
    }

    private fun stopAndFinish() {
        stopAudioOnly()
        AdhanAlarmService.stop(this)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(ADHAN_NOTIFICATION_ID)
        nm.cancel(ADHAN_NOTIFICATION_ID + 10)
        finish()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(adhanStoppedReceiver) }
            .onFailure { err -> Log.w(TAG, "AdhanAlarmActivity: unregisterReceiver failed", err) }
        stopAudioOnly()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ZadAlarm"
        const val EXTRA_PRAYER_NAME = "extra_prayer_name"
        const val EXTRA_MUEZZIN_ID = "extra_muezzin_id"
        const val EXTRA_CITY_NAME = "extra_city_name"
        const val EXTRA_IS_TEST = "extra_is_test"
        const val EXTRA_MANAGED_BY_SERVICE = "extra_managed_by_service"
        const val ADHAN_NOTIFICATION_ID = 3001
    }
}

@Composable
private fun AdhanAlarmScreen(
    prayerName: String,
    muezzinName: String,
    cityName: String,
    isTest: Boolean,
    pattern: IslamicPatternStyle,
    initialVolumeFraction: Float,
    onVolumeChanged: (Float) -> Unit,
    onStop: () -> Unit,
    onOpenApp: () -> Unit
) {
    var volumeFraction by remember { mutableFloatStateOf(initialVolumeFraction) }
    var clockText by remember { mutableStateOf("") }

    val context = androidx.compose.ui.platform.LocalContext.current
    val resolvedTz = remember(context) { NusukPreferences(context).load().resolvedTimeZone() }
    LaunchedEffect(resolvedTz) {
        val fmt = SimpleDateFormat("hh:mm", Locale("ar")).apply { timeZone = resolvedTz }
        val periodFmt = SimpleDateFormat("a", Locale("ar")).apply { timeZone = resolvedTz }
        while (true) {
            val now = Date()
            clockText = "${fmt.format(now)} ${periodFmt.format(now)}"
            delay(1000)
        }
    }

    val primaryAccent = MaterialTheme.colorScheme.primary
    val secondaryAccent = MaterialTheme.colorScheme.secondary
    val tertiaryAccent = MaterialTheme.colorScheme.tertiary

    val infiniteTransition = rememberInfiniteTransition(label = "adhan_modern_motion")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ripple_phase"
    )
    val equalizerPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "eq_phase"
    )
    val haloBreath by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "halo_breath"
    )

    val isMuted = volumeFraction <= 0.01f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF060B0E),
                        primaryAccent.copy(alpha = 0.22f),
                        Color(0xFF070C0F)
                    )
                )
            )
    ) {
        // Subtle Islamic geometric watermark
        IslamicPatternCanvas(
            style = pattern,
            color = primaryAccent,
            alpha = 0.06f,
            modifier = Modifier.fillMaxSize()
        )

        // Ambient celestial radial glow behind centerpiece
        Canvas(modifier = Modifier.fillMaxSize()) {
            val glowCenter = Offset(size.width / 2f, size.height * 0.36f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryAccent.copy(alpha = 0.26f),
                        secondaryAccent.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = glowCenter,
                    radius = size.minDimension * 0.62f
                ),
                radius = size.minDimension * 0.62f,
                center = glowCenter
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 16.dp)
                .widthIn(max = 520.dp)
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Modern Status & Location Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(
                                    color = if (isTest) secondaryAccent else tertiaryAccent,
                                    shape = CircleShape
                                )
                        )
                        Text(
                            text = stringResource(
                                if (isTest) R.string.adhan_alarm_badge_test else R.string.adhan_alarm_badge_prayer
                            ),
                            color = Color.White.copy(alpha = 0.92f),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = primaryAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = cityName,
                            color = Color.White.copy(alpha = 0.9f),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Centerpiece: Acoustic Ripple Halo, Live Clock, Calligraphic Title & Equalizer
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (clockText.isNotBlank()) {
                    Text(
                        text = clockText,
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = 44.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = Color.White.copy(alpha = 0.96f)
                    )
                }

                Box(
                    modifier = Modifier.size(168.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // 3 staggered concentric ripple waves
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maxRadius = size.minDimension / 2f
                        val minRadius = maxRadius * 0.48f
                        repeat(3) { index ->
                            val progress = (wavePhase + index / 3f) % 1f
                            val radius = minRadius + (maxRadius - minRadius) * progress
                            val alpha = (1f - progress) * 0.45f
                            drawCircle(
                                color = primaryAccent.copy(alpha = alpha),
                                radius = radius,
                                center = center,
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }
                    }

                    // Frosted center medallion
                    Surface(
                        shape = CircleShape,
                        color = primaryAccent.copy(alpha = 0.22f),
                        border = BorderStroke(1.5.dp, primaryAccent.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .size(92.dp)
                            .graphicsLayer {
                                scaleX = haloBreath
                                scaleY = haloBreath
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Mosque,
                                contentDescription = stringResource(R.string.adhan_alarm_icon_desc),
                                tint = Color.White,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.adhan_alarm_title, prayerName),
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontFamily = AmiriFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 36.sp
                        ),
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = primaryAccent.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, primaryAccent.copy(alpha = 0.30f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = primaryAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = muezzinName,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White.copy(alpha = 0.92f)
                            )
                            // Live animated equalizer bars
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.height(16.dp)
                            ) {
                                val heights = listOf(0.55f, 1.0f, 0.72f, 0.90f)
                                heights.forEachIndexed { idx, factor ->
                                    val barFraction = if (isMuted) {
                                        0.2f
                                    } else {
                                        val wave = abs(sin(equalizerPhase + idx * 1.15f))
                                        (0.25f + 0.75f * wave * factor).coerceIn(0.2f, 1f)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height((14f * barFraction).dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(primaryAccent)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Glassmorphic Volume & Preset Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                color = Color.White.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isMuted) {
                                    Icons.AutoMirrored.Rounded.VolumeOff
                                } else {
                                    Icons.AutoMirrored.Rounded.VolumeUp
                                },
                                contentDescription = stringResource(R.string.adhan_alarm_volume_label),
                                tint = primaryAccent,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.adhan_alarm_volume_label),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = primaryAccent.copy(alpha = 0.22f)
                        ) {
                            Text(
                                text = "${(volumeFraction * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Slider(
                        value = volumeFraction,
                        onValueChange = {
                            volumeFraction = it
                            onVolumeChanged(it)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("adhan_alarm_volume_slider"),
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = primaryAccent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.18f)
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            stringResource(R.string.adhan_alarm_preset_mute) to 0f,
                            stringResource(R.string.adhan_alarm_preset_medium) to 0.55f,
                            stringResource(R.string.adhan_alarm_preset_high) to 1f
                        ).forEach { (label, presetValue) ->
                            val isSelected = abs(volumeFraction - presetValue) < 0.08f
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) {
                                    primaryAccent.copy(alpha = 0.28f)
                                } else {
                                    Color.White.copy(alpha = 0.07f)
                                },
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isSelected) {
                                        primaryAccent.copy(alpha = 0.75f)
                                    } else {
                                        Color.White.copy(alpha = 0.12f)
                                    }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        volumeFraction = presetValue
                                        onVolumeChanged(presetValue)
                                    }
                                    .testTag("adhan_volume_preset_${(presetValue * 100).roundToInt()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Modern Pill Action Dock
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onStop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .testTag("adhan_alarm_stop_button"),
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primaryAccent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.adhan_alarm_stop_btn),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }

                OutlinedButton(
                    onClick = onOpenApp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("adhan_alarm_open_app_button"),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.White.copy(alpha = 0.05f),
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.adhan_alarm_open_app_btn),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }
    }
}
