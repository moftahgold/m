package ly.zadalmuslim.app.util

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import ly.zadalmuslim.app.model.PageAyahAudioItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AdhanPreviewState(
    val activeMuezzinId: String? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false
)

class AdhanPreviewPlayer(private val context: Context) {
    private var mediaPlayer: MediaPlayer? = null
    private val _state = MutableStateFlow(AdhanPreviewState())
    val state: StateFlow<AdhanPreviewState> = _state.asStateFlow()

    fun togglePreview(muezzinId: String, audioUrl: String?) {
        val current = _state.value
        if (current.activeMuezzinId == muezzinId && (current.isPlaying || current.isLoading)) {
            stop()
            return
        }
        stop()
        _state.value = AdhanPreviewState(
            activeMuezzinId = muezzinId,
            isPlaying = false,
            isLoading = true
        )
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val cachedFile = AdhanAudioCache.getCachedFile(context, muezzinId)
        if (cachedFile != null) {
            val startedLocal = runCatching {
                val mp = MediaPlayer()
                mediaPlayer = mp
                mp.setAudioAttributes(attrs)
                mp.setDataSource(cachedFile.absolutePath)
                mp.setOnCompletionListener { completed ->
                    if (mediaPlayer === completed) {
                        stop()
                    }
                }
                mp.setOnErrorListener { errored, _, _ ->
                    if (mediaPlayer === errored) {
                        playFallbackTone(muezzinId, attrs)
                    }
                    true
                }
                mp.prepare()
                mp.start()
                _state.value = AdhanPreviewState(
                    activeMuezzinId = muezzinId,
                    isPlaying = true,
                    isLoading = false
                )
            }.isSuccess
            if (startedLocal) return
        }

        if (!audioUrl.isNullOrBlank() && AdhanAudioCache.isNetworkConnected(context)) {
            runCatching {
                val mp = MediaPlayer()
                mediaPlayer = mp
                mp.setAudioAttributes(attrs)
                mp.setDataSource(audioUrl)
                mp.setOnPreparedListener { prepared ->
                    if (mediaPlayer !== prepared) return@setOnPreparedListener
                    _state.value = AdhanPreviewState(
                        activeMuezzinId = muezzinId,
                        isPlaying = true,
                        isLoading = false
                    )
                    prepared.start()
                }
                mp.setOnCompletionListener { completed ->
                    if (mediaPlayer === completed) {
                        stop()
                    }
                }
                mp.setOnErrorListener { errored, _, _ ->
                    if (mediaPlayer === errored) {
                        playFallbackTone(muezzinId, attrs)
                    }
                    true
                }
                mp.prepareAsync()
            }.onFailure {
                playFallbackTone(muezzinId, attrs)
            }
        } else {
            playFallbackTone(muezzinId, attrs)
        }
    }

    private fun playFallbackTone(muezzinId: String, attrs: AudioAttributes) {
        stop()
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: return
        runCatching {
            val mp = MediaPlayer()
            mediaPlayer = mp
            mp.setAudioAttributes(attrs)
            mp.setDataSource(context, uri)
            mp.setOnCompletionListener { completed ->
                if (mediaPlayer === completed) {
                    stop()
                }
            }
            mp.prepare()
            mp.start()
            _state.value = AdhanPreviewState(
                activeMuezzinId = muezzinId,
                isPlaying = true,
                isLoading = false
            )
        }.onFailure {
            stop()
        }
    }

    fun stop() {
        val currentPlayer = mediaPlayer
        mediaPlayer = null
        currentPlayer?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching {
                mp.reset()
                mp.release()
            }
        }
        _state.value = AdhanPreviewState()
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
