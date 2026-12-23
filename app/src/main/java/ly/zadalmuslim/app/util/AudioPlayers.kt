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

        val bundledRawResId = ly.zadalmuslim.app.data.AdhanManifestRepository.resolveBundledRawResId(context, muezzinId)
        if (bundledRawResId != 0) {
            val rawUri = android.net.Uri.parse("android.resource://${context.packageName}/$bundledRawResId")
            val startedRaw = runCatching {
                val mp = MediaPlayer()
                mediaPlayer = mp
                mp.setAudioAttributes(attrs)
                mp.setDataSource(context, rawUri)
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
            if (startedRaw) return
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
    val activeSurahNumber: Int? = null,
    val activeQariId: String? = null,
    val source: String = "",
    val errorMessage: String? = null
)

class MushafPageAudioPlayer {
    private var mediaPlayer: MediaPlayer? = null
    private var queue: List<PageAyahAudioItem> = emptyList()
    private var currentQariId: String = "ar.alafasy"

    @Volatile
    internal var networkCheckOverride: ((Context) -> Boolean)? = null

    private val _state = MutableStateFlow(MushafAudioState())
    val state: StateFlow<MushafAudioState> = _state.asStateFlow()

    /**
     * Local-first surah playback.
     * Plays a verified local MP3 completely offline when [localFile] is valid.
     * Only streams over HTTPS when no local file exists, [streamUrl] is HTTPS, and device is online.
     * Never triggers automatic downloads.
     */
    fun playSurah(
        context: Context,
        qariId: String,
        surahNumber: Int,
        surahNameAr: String,
        localFile: java.io.File?,
        streamUrl: String?
    ): Boolean {
        stop()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        // 1. Local-first offline playback
        if (localFile != null && localFile.exists() && localFile.isFile && localFile.length() > 0L) {
            val startedLocal = runCatching {
                val mp = MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    setDataSource(localFile.absolutePath)
                    setOnCompletionListener { completed ->
                        if (mediaPlayer === completed) stop()
                    }
                    setOnErrorListener { errored, _, _ ->
                        if (mediaPlayer === errored) {
                            _state.value = MushafAudioState(
                                isPlaying = false,
                                isLoading = false,
                                activeSurahNumber = surahNumber,
                                activeQariId = qariId,
                                currentSurahName = surahNameAr,
                                errorMessage = "تعذّر تشغيل الملف المحلي للتلاوة."
                            )
                            releasePlayerOnly()
                        }
                        true
                    }
                    prepare()
                    start()
                }
                mediaPlayer = mp
                _state.value = MushafAudioState(
                    isPlaying = true,
                    isLoading = false,
                    currentSurahName = surahNameAr,
                    activeSurahNumber = surahNumber,
                    activeQariId = qariId,
                    source = SOURCE_LOCAL_OFFLINE
                )
            }.isSuccess
            if (startedLocal) return true
        }

        // 2. Optional HTTPS streaming only when explicitly triggered & online
        val validHttps = !streamUrl.isNullOrBlank() && AdhanAudioCache.isHttpsUrl(streamUrl)
        val isOnline = networkCheckOverride?.invoke(context) ?: AdhanAudioCache.isNetworkConnected(context)
        if (!validHttps || !isOnline) {
            _state.value = MushafAudioState(
                isPlaying = false,
                isLoading = false,
                currentSurahName = surahNameAr,
                activeSurahNumber = surahNumber,
                activeQariId = qariId,
                errorMessage = if (!validHttps) {
                    "التلاوة غير محمّلة ولا يوجد رابط HTTPS مرخّص مهيّأ لها."
                } else {
                    "التلاوة غير محمّلة ولا يوجد اتصال بالإنترنت."
                }
            )
            return false
        }

        _state.value = MushafAudioState(
            isPlaying = true,
            isLoading = true,
            currentSurahName = surahNameAr,
            activeSurahNumber = surahNumber,
            activeQariId = qariId,
            source = SOURCE_ONLINE_STREAM
        )
        return runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(streamUrl)
                setOnPreparedListener { prepared ->
                    if (mediaPlayer !== prepared) return@setOnPreparedListener
                    _state.value = _state.value.copy(isLoading = false, isPlaying = true)
                    prepared.start()
                }
                setOnCompletionListener { completed ->
                    if (mediaPlayer === completed) stop()
                }
                setOnErrorListener { errored, _, _ ->
                    if (mediaPlayer === errored) {
                        _state.value = MushafAudioState(
                            isPlaying = false,
                            isLoading = false,
                            currentSurahName = surahNameAr,
                            activeSurahNumber = surahNumber,
                            activeQariId = qariId,
                            errorMessage = "تعذّر بث التلاوة عبر الإنترنت."
                        )
                        releasePlayerOnly()
                    }
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
            true
        }.getOrElse {
            _state.value = MushafAudioState(
                isPlaying = false,
                isLoading = false,
                currentSurahName = surahNameAr,
                activeSurahNumber = surahNumber,
                activeQariId = qariId,
                errorMessage = "تعذّر تشغيل التلاوة."
            )
            releasePlayerOnly()
            false
        }
    }

    fun playPage(
        ayahs: List<PageAyahAudioItem>,
        qariId: String,
        manifestStreamUrl: String? = null
    ) {
        if (ayahs.isEmpty()) {
            _state.value = MushafAudioState(errorMessage = "لا توجد آيات صوتية لهذه الصفحة")
            return
        }
        stop()
        val safeUrl = manifestStreamUrl?.trim().takeIf { !it.isNullOrBlank() && AdhanAudioCache.isHttpsUrl(it) }
        if (safeUrl == null) {
            _state.value = MushafAudioState(
                isPlaying = false,
                isLoading = false,
                activeQariId = qariId,
                errorMessage = "لا يوجد رابط تلاوة HTTPS مرخّص وموثّق في recitation_manifest.json لهذا القارئ."
            )
            return
        }
        queue = ayahs
        currentQariId = qariId
        playIndex(0, safeUrl)
    }

    private fun playIndex(index: Int, verifiedHttpsUrl: String) {
        if (index !in queue.indices) {
            stop()
            return
        }
        val item = queue[index]

        releasePlayerOnly()
        _state.value = MushafAudioState(
            isPlaying = true,
            isLoading = true,
            currentAyahIndex = index,
            totalAyahs = queue.size,
            currentSurahName = item.surahNameAr,
            currentAyahNumber = item.numberInSurah,
            activeQariId = currentQariId,
            source = SOURCE_ONLINE_STREAM
        )

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(verifiedHttpsUrl)
                setOnPreparedListener {
                    _state.value = _state.value.copy(isLoading = false, isPlaying = true)
                    it.start()
                }
                setOnCompletionListener {
                    playIndex(index + 1, verifiedHttpsUrl)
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

    companion object {
        const val SOURCE_LOCAL_OFFLINE = "local_offline"
        const val SOURCE_ONLINE_STREAM = "online_stream"
    }
}
