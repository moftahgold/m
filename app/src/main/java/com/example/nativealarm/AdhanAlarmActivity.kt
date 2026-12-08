package com.example.nativealarm

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.MainActivity
import com.example.data.NusukPreferences
import com.example.model.AppThemePreset
import com.example.model.IslamicPatternStyle
import com.example.model.NusukCatalog
import com.example.ui.components.IslamicPatternCanvas
import com.example.ui.theme.NusukTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class AdhanAlarmActivity : ComponentActivity() {

    private var mediaPlayer: MediaPlayer? = null
    private lateinit var audioManager: AudioManager
    private var maxAlarmVolume: Int = 7

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureLockScreenWindow()

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        maxAlarmVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1)

        val prefs = NusukPreferences(this)
        val settings = prefs.load()
        val prayerName = intent.getStringExtra(EXTRA_PRAYER_NAME) ?: "الفجر"
        val muezzinId = intent.getStringExtra(EXTRA_MUEZZIN_ID) ?: settings.muezzinId
        val cityName = intent.getStringExtra(EXTRA_CITY_NAME) ?: settings.cityNameAr
        val isTest = intent.getBooleanExtra(EXTRA_IS_TEST, false)
        val muezzin = NusukCatalog.muezzins.firstOrNull { it.id == muezzinId }
            ?: NusukCatalog.muezzins.first()

        // Apply saved Adhan volume percent to STREAM_ALARM
        val targetVol = ((settings.adhanVolumePercent / 100f) * maxAlarmVolume).roundToInt()
            .coerceIn(0, maxAlarmVolume)
        runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, targetVol, 0)
        }

        startAdhanAudio(muezzin.audioUrl)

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
                                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, newVol, 0)
                            }
                            prefs.update { it.copy(adhanVolumePercent = (fraction * 100).roundToInt()) }
                        },
                        onStop = {
                            stopAndFinish()
                        },
                        onOpenApp = {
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

    private fun configureLockScreenWindow() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            keyguardManager.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
    }

    private fun startAdhanAudio(audioUrl: String?) {
        stopAudioOnly()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        if (!audioUrl.isNullOrBlank()) {
            val mp = MediaPlayer()
            mediaPlayer = mp
            runCatching {
                mp.setAudioAttributes(attrs)
                mp.setDataSource(audioUrl)
                mp.setOnPreparedListener { it.start() }
                mp.setOnCompletionListener { /* Finished Adhan cleanly */ }
                mp.setOnErrorListener { _, _, _ ->
                    playFallbackAlarmTone(attrs)
                    true
                }
                mp.prepareAsync()
            }.onFailure {
                playFallbackAlarmTone(attrs)
            }
        } else {
            playFallbackAlarmTone(attrs)
        }
    }

    private fun playFallbackAlarmTone(attrs: AudioAttributes) {
        stopAudioOnly()
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: return
        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(this@AdhanAlarmActivity, uri)
                isLooping = true
                prepare()
                start()
            }
            mediaPlayer = mp
        }
    }

    private fun stopAudioOnly() {
        mediaPlayer?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        }
        mediaPlayer = null
    }

    private fun stopAndFinish() {
        stopAudioOnly()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(ADHAN_NOTIFICATION_ID)
        finish()
    }

    override fun onDestroy() {
        stopAudioOnly()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PRAYER_NAME = "extra_prayer_name"
        const val EXTRA_MUEZZIN_ID = "extra_muezzin_id"
        const val EXTRA_CITY_NAME = "extra_city_name"
        const val EXTRA_IS_TEST = "extra_is_test"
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

    LaunchedEffect(Unit) {
        val fmt = SimpleDateFormat("hh:mm:ss a", Locale("ar"))
        while (true) {
            clockText = fmt.format(Date())
            delay(1000)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "adhan_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF041C16),
                        Color(0xFF064E3B),
                        Color(0xFF031510)
                    )
                )
            )
    ) {
        IslamicPatternCanvas(
            style = pattern,
            color = Color(0xFFFBBF24),
            alpha = 0.08f,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .widthIn(max = 520.dp)
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.White.copy(alpha = 0.14f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = Color(0xFFFDE68A),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isTest) "معاينة نافذة الأذان الكاملة" else "حان الآن موعد الصلاة",
                        color = Color(0xFFFDE68A),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .scale(pulseScale)
                        .background(
                            color = Color(0xFFFBBF24).copy(alpha = 0.18f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mosque,
                        contentDescription = "أذان الصلاة",
                        tint = Color(0xFFFDE68A),
                        modifier = Modifier.size(54.dp)
                    )
                }

                Text(
                    text = "أذان صلاة $prayerName",
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 34.sp
                    ),
                    color = Color.White,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "$muezzinName • $cityName",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFFD1FAE5),
                    textAlign = TextAlign.Center
                )

                Text(
                    text = clockText,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = Color(0xFFFDE68A)
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = Color.Black.copy(alpha = 0.35f)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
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
                                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "مستوى صوت الأذان",
                                tint = Color(0xFFFDE68A)
                            )
                            Text(
                                text = "التحكم في صوت الأذان",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White
                            )
                        }
                        Text(
                            text = "${(volumeFraction * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color(0xFFFDE68A)
                        )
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
                            thumbColor = Color(0xFFFBBF24),
                            activeTrackColor = Color(0xFFFBBF24),
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "كتم" to 0f,
                            "متوسط" to 0.55f,
                            "مرتفع" to 1f
                        ).forEach { (label, presetValue) ->
                            FilledTonalButton(
                                onClick = {
                                    volumeFraction = presetValue
                                    onVolumeChanged(presetValue)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("adhan_volume_preset_${(presetValue * 100).roundToInt()}"),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = Color.White.copy(alpha = 0.14f),
                                    contentColor = Color.White
                                )
                            ) {
                                Text(text = label, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onStop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("adhan_alarm_stop_button"),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFFBBF24),
                        contentColor = Color(0xFF042F2E)
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = "إيقاف الأذان",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }

                OutlinedButton(
                    onClick = onOpenApp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("adhan_alarm_open_app_button"),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = "فتح تطبيق نُسك",
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }
        }
    }
}
