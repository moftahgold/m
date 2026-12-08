package com.example.util

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import com.example.model.PageAyahAudioItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AdhanPreviewPlayer(private val context: Context) {
    private var mediaPlayer: MediaPlayer? = null
    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    fun togglePreview(audioUrl: String?) {
        if (_isPlaying.value) {
            stop()
            return
        }
        stop()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        if (!audioUrl.isNullOrBlank()) {
            runCatching {
                val mp = MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    setDataSource(audioUrl)
                    setOnPreparedListener {
                        _isPlaying.value = true
                        it.start()
                    }
                    setOnCompletionListener { stop() }
                    setOnErrorListener { _, _, _ ->
                        playFallbackTone(attrs)
                        true
                    }
                    prepareAsync()
                }
                mediaPlayer = mp
            }.onFailure {
                playFallbackTone(attrs)
            }
        } else {
            playFallbackTone(attrs)
        }
    }

    private fun playFallbackTone(attrs: AudioAttributes) {
        stop()
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: return
        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(context, uri)
                setOnCompletionListener { stop() }
                prepare()
                start()
            }
            mediaPlayer = mp
            _isPlaying.value = true
        }
    }

    fun stop() {
        mediaPlayer?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        }
        mediaPlayer = null
        _isPlaying.value = false
    }
}

data class MushafAudioState(
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val currentAyahIndex: Int = 0,
    val totalAyahs: Int = 0,
    val currentSurahName: String = "",
    val currentAyahNumber: Int = 0,
    val errorMessage: String? = null
)

class MushafPageAudioPlayer {
    private var mediaPlayer: MediaPlayer? = null
    private var queue: List<PageAyahAudioItem> = emptyList()
    private var currentQariId: String = "ar.alafasy"

    private val _state = MutableStateFlow(MushafAudioState())
    val state: StateFlow<MushafAudioState> = _state.asStateFlow()

    fun playPage(ayahs: List<PageAyahAudioItem>, qariId: String) {
        if (ayahs.isEmpty()) {
            _state.value = MushafAudioState(errorMessage = "لا توجد آيات صوتية لهذه الصفحة")
            return
        }
        stop()
        queue = ayahs
        currentQariId = qariId
        playIndex(0)
    }

    private fun playIndex(index: Int) {
        if (index !in queue.indices) {
            stop()
            return
        }
        val item = queue[index]
        val url = "https://cdn.islamic.network/quran/audio/128/$currentQariId/${item.globalNumber}.mp3"

        releasePlayerOnly()
        _state.value = MushafAudioState(
            isPlaying = true,
            isLoading = true,
            currentAyahIndex = index,
            totalAyahs = queue.size,
            currentSurahName = item.surahNameAr,
            currentAyahNumber = item.numberInSurah
        )

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(url)
                setOnPreparedListener {
                    _state.value = _state.value.copy(isLoading = false, isPlaying = true)
                    it.start()
                }
                setOnCompletionListener {
                    playIndex(index + 1)
                }
                setOnErrorListener { _, _, _ ->
                    _state.value = MushafAudioState(
                        isPlaying = false,
                        isLoading = false,
                        errorMessage = "تعذر تشغيل التلاوة — تحقق من الاتصال"
                    )
                    releasePlayerOnly()
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
        }.onFailure {
            _state.value = MushafAudioState(
                isPlaying = false,
                isLoading = false,
                errorMessage = "تعذر تشغيل التلاوة"
            )
            releasePlayerOnly()
        }
    }

    fun stop() {
        releasePlayerOnly()
        queue = emptyList()
        _state.value = MushafAudioState()
    }

    private fun releasePlayerOnly() {
        mediaPlayer?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        }
        mediaPlayer = null
    }
}
