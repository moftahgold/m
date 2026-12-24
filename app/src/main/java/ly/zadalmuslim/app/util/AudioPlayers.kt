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
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

private sealed class PreviewSource {
    data class LocalFile(val path: String) : PreviewSource()
    data class BundledRaw(val resId: Int) : PreviewSource()
    data class RemoteHttps(val url: String) : PreviewSource()
}

class AdhanPreviewPlayer(private val context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
    private var audioFocusRequest: android.media.AudioFocusRequest? = null
    private var mediaPlayer: MediaPlayer? = null
    private val _state = MutableStateFlow(AdhanPreviewState())
    val state: StateFlow<AdhanPreviewState> = _state.asStateFlow()

    @Volatile
    internal var networkCheckOverride: ((Context) -> Boolean)? = null

    private val focusChangeListener = android.media.AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            android.media.AudioManager.AUDIOFOCUS_LOSS,
            android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> stop()
        }
    }

    init {
        registerActiveInstance(this)
    }

    fun togglePreview(muezzinId: String, audioUrl: String?) {
        val current = _state.value
        if (current.activeMuezzinId == muezzinId && (current.isPlaying || current.isLoading)) {
            stop()
            return
        }
        stop()
        registerActiveInstance(this)

        val info = ly.zadalmuslim.app.data.AdhanManifestRepository.findMuezzin(appContext, muezzinId)
        val cachedFile = AdhanAudioCache.getCachedFile(
            context = appContext,
            muezzinId = muezzinId,
            expectedSizeBytes = info?.sizeBytes ?: 0L,
            expectedSha256 = info?.sha256.orEmpty()
        )
        val bundledRawResId = ly.zadalmuslim.app.data.AdhanManifestRepository.resolveBundledRawResId(appContext, muezzinId)
        val isOnline = networkCheckOverride?.invoke(appContext) ?: AdhanAudioCache.isNetworkConnected(appContext)
        val resolvedHttpsUrl = audioUrl?.takeIf { AdhanAudioCache.isHttpsUrl(it) }

        val source: PreviewSource? = when {
            cachedFile != null && cachedFile.exists() && cachedFile.length() > 0L ->
                PreviewSource.LocalFile(cachedFile.absolutePath)
            bundledRawResId != 0 ->
                PreviewSource.BundledRaw(bundledRawResId)
            resolvedHttpsUrl != null && isOnline ->
                PreviewSource.RemoteHttps(resolvedHttpsUrl)
            else -> null
        }

        if (source == null) {
            val errorMsg = if (resolvedHttpsUrl != null && !isOnline) {
                appContext.getString(ly.zadalmuslim.app.R.string.muezzin_preview_no_connection)
            } else {
                appContext.getString(ly.zadalmuslim.app.R.string.muezzin_preview_failed)
            }
            android.util.Log.i(TAG, "AdhanPreviewPlayer: no playable source for id=$muezzinId online=$isOnline")
            _state.value = AdhanPreviewState(
                activeMuezzinId = muezzinId,
                isPlaying = false,
                isLoading = false,
                errorMessage = errorMsg
            )
            return
        }

        val sourceLabel = when (source) {
            is PreviewSource.LocalFile -> "local_file:${source.path}"
            is PreviewSource.BundledRaw -> "bundled_raw:${source.resId}"
            is PreviewSource.RemoteHttps -> "https_stream"
        }
        android.util.Log.i(TAG, "AdhanPreviewPlayer: starting preview id=$muezzinId source=$sourceLabel")

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        if (!requestTransientAudioFocus(attrs)) {
            android.util.Log.w(TAG, "AdhanPreviewPlayer: audio focus denied for id=$muezzinId")
            _state.value = AdhanPreviewState(
                activeMuezzinId = muezzinId,
                isPlaying = false,
                isLoading = false,
                errorMessage = appContext.getString(ly.zadalmuslim.app.R.string.muezzin_preview_failed)
            )
            return
        }

        _state.value = AdhanPreviewState(
            activeMuezzinId = muezzinId,
            isPlaying = false,
            isLoading = true,
            errorMessage = null
        )

        var allocatedPlayer: MediaPlayer? = null
        runCatching {
            val mp = MediaPlayer().also { allocatedPlayer = it }
            mediaPlayer = mp
            mp.setAudioAttributes(attrs)
            when (source) {
                is PreviewSource.LocalFile -> mp.setDataSource(source.path)
                is PreviewSource.BundledRaw -> {
                    val rawUri = android.net.Uri.parse("android.resource://${appContext.packageName}/${source.resId}")
                    mp.setDataSource(appContext, rawUri)
                }
                is PreviewSource.RemoteHttps -> mp.setDataSource(source.url)
            }
            mp.setOnPreparedListener { prepared ->
                if (mediaPlayer !== prepared) return@setOnPreparedListener
                _state.value = AdhanPreviewState(
                    activeMuezzinId = muezzinId,
                    isPlaying = true,
                    isLoading = false,
                    errorMessage = null
                )
                runCatching { prepared.start() }.onFailure { err ->
                    android.util.Log.w(TAG, "AdhanPreviewPlayer: start failed id=$muezzinId", err)
                    failWithError(muezzinId, appContext.getString(ly.zadalmuslim.app.R.string.muezzin_preview_failed))
                }
            }
            mp.setOnCompletionListener { completed ->
                if (mediaPlayer === completed) {
                    stop()
                }
            }
            mp.setOnErrorListener { errored, what, extra ->
                if (mediaPlayer === errored) {
                    android.util.Log.w(TAG, "AdhanPreviewPlayer: playback error id=$muezzinId what=$what extra=$extra")
                    failWithError(muezzinId, appContext.getString(ly.zadalmuslim.app.R.string.muezzin_preview_failed))
                }
                true
            }
            mp.prepareAsync()
        }.onFailure { err ->
            android.util.Log.w(TAG, "AdhanPreviewPlayer: setDataSource/prepareAsync failed id=$muezzinId", err)
            if (mediaPlayer === allocatedPlayer) {
                mediaPlayer = null
            }
            allocatedPlayer?.let { failed ->
                runCatching { failed.reset() }
                runCatching { failed.release() }
            }
            abandonAudioFocus()
            _state.value = AdhanPreviewState(
                activeMuezzinId = muezzinId,
                isPlaying = false,
                isLoading = false,
                errorMessage = appContext.getString(ly.zadalmuslim.app.R.string.muezzin_preview_failed)
            )
        }
    }

    private fun failWithError(muezzinId: String, message: String) {
        releasePlayerOnly()
        abandonAudioFocus()
        _state.value = AdhanPreviewState(
            activeMuezzinId = muezzinId,
            isPlaying = false,
            isLoading = false,
            errorMessage = message
        )
    }

    private fun requestTransientAudioFocus(attrs: AudioAttributes): Boolean {
        return runCatching {
            val result = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                val req = android.media.AudioFocusRequest.Builder(
                    android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener(focusChangeListener)
                    .build()
                audioFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    focusChangeListener,
                    android.media.AudioManager.STREAM_MUSIC,
                    android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
            result == android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }.getOrDefault(false)
    }

    private fun abandonAudioFocus() {
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(focusChangeListener)
            }
        }
    }

    private fun releasePlayerOnly() {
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
    }

    fun stop() {
        releasePlayerOnly()
        abandonAudioFocus()
        _state.value = AdhanPreviewState()
    }

    companion object {
        private const val TAG = "ZadAlarm"

        @Volatile
        private var activePlayerRef: java.lang.ref.WeakReference<AdhanPreviewPlayer>? = null

        private fun registerActiveInstance(player: AdhanPreviewPlayer) {
            activePlayerRef = java.lang.ref.WeakReference(player)
        }

        /** Stops any running preview immediately (e.g., when a real Adhan alarm begins). */
        fun stopActiveInstance() {
            activePlayerRef?.get()?.stop()
        }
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
