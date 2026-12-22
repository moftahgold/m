package ly.zadalmuslim.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.SettingsRepository
import ly.zadalmuslim.app.data.quran.QuranRepository
import ly.zadalmuslim.app.data.quran.QuranTextSourceMeta
import ly.zadalmuslim.app.data.quran.RecitationAudioRepository
import ly.zadalmuslim.app.data.quran.RecitationDownloadWorker
import ly.zadalmuslim.app.data.quran.RecitationManifestRepository
import ly.zadalmuslim.app.model.MushafEdition
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.SurahIndexItem
import ly.zadalmuslim.app.util.MushafPageAudioPlayer

/**
 * Independent [ViewModel] owning Mushaf pages, offline Quran DB search/bookmarks,
 * khatmah progress, recitation playback, and offline recitation storage.
 */
class QuranViewModel(
    private val appContext: Context,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val quranRepository = QuranRepository.getInstance(appContext)
    private val mushafAudioPlayer = MushafPageAudioPlayer()
    private var readerLoadJob: Job? = null
    private var ayahSearchJob: Job? = null

    private val _uiState = MutableStateFlow(QuranUiState())
    val uiState: StateFlow<QuranUiState> = _uiState.asStateFlow()

    init {
        observeQuranFlows()
        observeAudioFlows()
        initQuranLocalDatabase()
    }

    private fun observeAudioFlows() {
        viewModelScope.launch {
            mushafAudioPlayer.state.collect { audioState ->
                _uiState.update { it.copy(mushafAudioState = audioState) }
            }
        }
        viewModelScope.launch {
            RecitationAudioRepository.downloadStates.collect { recStates ->
                _uiState.update { it.copy(recitationDownloadStates = recStates) }
            }
        }
    }

    private fun observeQuranFlows() {
        viewModelScope.launch {
            quranRepository.sourceMeta.collect { meta ->
                _uiState.update { it.copy(quranSourceMeta = meta) }
            }
        }
        viewModelScope.launch {
            quranRepository.surahsFlow.collect { entities ->
                if (entities.isNotEmpty()) {
                    val mapped = entities.map { s ->
                        SurahIndexItem(
                            number = s.number,
                            nameAr = s.nameAr,
                            revelationTypeAr = s.revelationTypeAr,
                            ayahsCount = s.ayahsCount,
                            startPage = s.startPage
                        )
                    }
                    _uiState.update { it.copy(surahList = mapped) }
                }
            }
        }
        viewModelScope.launch {
            quranRepository.bookmarksFlow.collect { list ->
                _uiState.update { it.copy(quranBookmarks = list) }
            }
        }
        viewModelScope.launch {
            quranRepository.readingProgressFlow.collect { progress ->
                _uiState.update { it.copy(readingProgress = progress) }
            }
        }
    }

    private fun initQuranLocalDatabase() {
        viewModelScope.launch(Dispatchers.IO) {
            val meta = runCatching { quranRepository.ensureInitialized() }
                .getOrDefault(QuranTextSourceMeta())
            val qariId = settingsRepository.current.qariId
            runCatching { RecitationAudioRepository.refreshLocalStates(appContext, qariId) }
            val progress = runCatching { quranRepository.getReadingProgress() }.getOrNull()
            val initialSurah = progress?.surahNumber?.coerceIn(1, 114) ?: 1
            val initialAyahs = if (meta.isLoaded) {
                runCatching { quranRepository.getAyahsBySurah(initialSurah) }.getOrDefault(emptyList())
            } else emptyList()
            val dbSize = runCatching { quranRepository.getDatabaseSizeBytes() }.getOrDefault(0L)
            val recItems = runCatching { RecitationAudioRepository.getDownloadedEntries(appContext) }.getOrDefault(emptyList())
            val recTotal = runCatching { RecitationAudioRepository.getTotalRecitationsSizeBytes(appContext) }.getOrDefault(0L)
            _uiState.update {
                it.copy(
                    quranSourceMeta = meta,
                    activeReaderSurahNumber = initialSurah,
                    activeReaderTargetAyah = progress?.ayahNumber ?: 1,
                    activeReaderAyahs = initialAyahs,
                    quranDbSizeBytes = dbSize,
                    downloadedRecitations = recItems,
                    totalRecitationsSizeBytes = recTotal
                )
            }
        }
    }

    fun goToMushafPage(page: Int) {
        val safePage = page.coerceIn(1, 604)
        if (mushafAudioPlayer.state.value.isPlaying) {
            mushafAudioPlayer.stop()
        }
        settingsRepository.update { it.copy(currentPage = safePage) }
    }

    fun saveBookmarkCurrentPage() {
        val page = settingsRepository.current.currentPage
        settingsRepository.update { it.copy(bookmarkPage = page) }
        _uiState.update {
            it.copy(snackbarMessage = appContext.getString(R.string.msg_bookmark_saved_page, page))
        }
    }

    fun goToBookmarkedPage() {
        goToMushafPage(settingsRepository.current.bookmarkPage)
    }

    fun updateSurahSearch(query: String) {
        _uiState.update { it.copy(surahSearchQuery = query) }
        ayahSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _uiState.update { it.copy(ayahSearchHits = emptyList()) }
            return
        }
        ayahSearchJob = viewModelScope.launch {
            delay(180L)
            val hits = runCatching {
                quranRepository.searchAyahsOffline(trimmed, limit = 60)
            }.getOrDefault(emptyList())
            _uiState.update { it.copy(ayahSearchHits = hits) }
        }
    }

    fun openSurahInReader(surahNumber: Int, targetAyah: Int = 1) {
        val safeSurah = surahNumber.coerceIn(1, 114)
        val safeAyah = targetAyah.coerceAtLeast(1)
        val startPage = NusukCatalog.surahStartPages.getOrElse(safeSurah - 1) { 1 }
        _uiState.update {
            it.copy(
                activeReaderSurahNumber = safeSurah,
                activeReaderTargetAyah = safeAyah
            )
        }
        readerLoadJob?.cancel()
        readerLoadJob = viewModelScope.launch {
            val ayahs = runCatching { quranRepository.getAyahsBySurah(safeSurah) }
                .getOrDefault(emptyList())
            val resolvedPage = ayahs.firstOrNull { it.numberInSurah == safeAyah }?.page?.takeIf { it > 0 }
                ?: startPage
            _uiState.update {
                it.copy(
                    activeReaderAyahs = ayahs,
                    activeReaderTargetAyah = safeAyah
                )
            }
            runCatching {
                quranRepository.saveReadingProgress(
                    surahNumber = safeSurah,
                    ayahNumber = safeAyah,
                    page = resolvedPage
                )
            }
        }
    }

    fun saveReaderProgress(
        surahNumber: Int,
        ayahNumber: Int,
        page: Int,
        scrollIndex: Int = 0,
        scrollOffset: Int = 0
    ) {
        viewModelScope.launch {
            runCatching {
                quranRepository.saveReadingProgress(
                    surahNumber = surahNumber,
                    ayahNumber = ayahNumber,
                    page = page,
                    scrollIndex = scrollIndex,
                    scrollOffset = scrollOffset
                )
            }
        }
    }

    fun toggleAyahBookmark(surahNumber: Int, surahNameAr: String, ayahNumber: Int, page: Int) {
        viewModelScope.launch {
            val added = runCatching {
                quranRepository.toggleBookmark(
                    surahNumber = surahNumber,
                    surahNameAr = surahNameAr,
                    ayahNumber = ayahNumber,
                    page = page
                )
            }.getOrNull() ?: return@launch
            _uiState.update {
                it.copy(
                    snackbarMessage = if (added) {
                        appContext.getString(R.string.msg_ayah_bookmark_added, surahNameAr, ayahNumber)
                    } else {
                        appContext.getString(R.string.msg_ayah_bookmark_removed, surahNameAr, ayahNumber)
                    }
                )
            }
        }
    }

    fun removeBookmarkById(id: Long) {
        viewModelScope.launch {
            runCatching { quranRepository.removeBookmarkById(id) }
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_bookmark_deleted)) }
        }
    }

    fun setQuranFontSize(sizeSp: Int) {
        settingsRepository.update { it.copy(quranFontSizeSp = sizeSp.coerceIn(16, 40)) }
    }

    fun setQuranFontFamily(familyId: String) {
        val safe = if (familyId == "ibm_plex") "ibm_plex" else "amiri"
        settingsRepository.update { it.copy(quranFontFamilyId = safe) }
    }

    fun setShowMushafStorage(show: Boolean) {
        _uiState.update { it.copy(showMushafStorage = show) }
        if (show) refreshMushafStorageInfo()
    }

    fun refreshMushafStorageInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            val dbSize = runCatching { quranRepository.getDatabaseSizeBytes() }.getOrDefault(0L)
            val recItems = runCatching { RecitationAudioRepository.getDownloadedEntries(appContext) }
                .getOrDefault(emptyList())
            val recTotal = runCatching { RecitationAudioRepository.getTotalRecitationsSizeBytes(appContext) }
                .getOrDefault(0L)
            _uiState.update {
                it.copy(
                    quranDbSizeBytes = dbSize,
                    downloadedRecitations = recItems,
                    totalRecitationsSizeBytes = recTotal
                )
            }
        }
    }

    fun toggleSurahRecitation(surahNumber: Int, surahNameAr: String) {
        val audioState = _uiState.value.mushafAudioState
        val qariId = settingsRepository.current.qariId
        if (audioState.isPlaying && audioState.activeSurahNumber == surahNumber && audioState.activeQariId == qariId) {
            mushafAudioPlayer.stop()
            return
        }
        viewModelScope.launch {
            val (localFile, entry) = withContext(Dispatchers.IO) {
                val manifestEntry = RecitationManifestRepository.findEntry(appContext, qariId, surahNumber)
                val valid = RecitationAudioRepository.getValidLocalSurahFile(
                    context = appContext,
                    qariId = qariId,
                    surahNumber = surahNumber,
                    expectedSizeBytes = manifestEntry.sizeBytes,
                    expectedSha256 = manifestEntry.sha256
                )
                valid to manifestEntry
            }
            val started = mushafAudioPlayer.playSurah(
                context = appContext,
                qariId = qariId,
                surahNumber = surahNumber,
                surahNameAr = surahNameAr,
                localFile = localFile,
                streamUrl = entry.audioUrl
            )
            if (!started) {
                val errMsg = mushafAudioPlayer.state.value.errorMessage
                if (!errMsg.isNullOrBlank()) {
                    _uiState.update { it.copy(snackbarMessage = errMsg) }
                }
            }
        }
    }

    fun downloadSurahRecitation(surahNumber: Int) {
        val qariId = settingsRepository.current.qariId
        val entry = RecitationManifestRepository.findEntry(appContext, qariId, surahNumber)
        if (!RecitationManifestRepository.isValidHttpsUrl(entry.audioUrl)) {
            _uiState.update {
                it.copy(snackbarMessage = appContext.getString(R.string.msg_recitation_no_https))
            }
            return
        }
        val wifiOnly = settingsRepository.current.downloadOnWifiOnly
        RecitationDownloadWorker.enqueueDownload(appContext, qariId, surahNumber, wifiOnly)
        _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_recitation_download_queued)) }
    }

    fun pauseSurahRecitationDownload(surahNumber: Int) {
        RecitationAudioRepository.pauseDownload(settingsRepository.current.qariId, surahNumber)
    }

    fun cancelSurahRecitationDownload(surahNumber: Int) {
        RecitationDownloadWorker.cancelDownload(appContext, settingsRepository.current.qariId, surahNumber)
        refreshMushafStorageInfo()
    }

    fun deleteSurahRecitation(qariId: String, surahNumber: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val deleted = RecitationAudioRepository.deleteRecitation(appContext, qariId, surahNumber)
            refreshMushafStorageInfo()
            _uiState.update {
                it.copy(
                    snackbarMessage = if (deleted) {
                        appContext.getString(R.string.msg_recitation_deleted)
                    } else {
                        appContext.getString(R.string.msg_recitation_delete_failed)
                    }
                )
            }
        }
    }

    fun deleteAllSurahRecitations() {
        viewModelScope.launch(Dispatchers.IO) {
            val count = RecitationAudioRepository.deleteAllRecitations(appContext)
            refreshMushafStorageInfo()
            _uiState.update {
                it.copy(snackbarMessage = appContext.getString(R.string.msg_recitations_deleted_all, count))
            }
        }
    }

    fun selectMushafEdition(edition: MushafEdition) {
        settingsRepository.update { it.copy(mushafEditionId = edition.id) }
    }

    fun selectQari(qariId: String) {
        settingsRepository.update { it.copy(qariId = qariId) }
        viewModelScope.launch(Dispatchers.IO) {
            RecitationAudioRepository.refreshLocalStates(appContext, qariId)
        }
    }

    fun togglePageAudioPlayback() {
        if (_uiState.value.mushafAudioState.isPlaying) {
            mushafAudioPlayer.stop()
            return
        }
        val page = settingsRepository.current.currentPage
        val surahNumber = NusukCatalog.surahStartPages
            .indexOfLast { it <= page }
            .let { if (it >= 0) it + 1 else 1 }
        val surahName = NusukCatalog.defaultSurahList
            .firstOrNull { it.number == surahNumber }?.nameAr ?: "سورة $surahNumber"
        toggleSurahRecitation(surahNumber, surahName)
    }

    fun setKhatmahTargetDays(days: Int) {
        settingsRepository.update { it.copy(khatmahTargetDays = days.coerceIn(7, 365)) }
    }

    fun markCurrentMushafPageRead() {
        val updated = settingsRepository.update { snapshot ->
            val nextTotal = (snapshot.khatmahCompletedTotal + 1).coerceAtMost(604)
            val nextToday = snapshot.khatmahReadTodayPages + 1
            snapshot.copy(
                khatmahCompletedTotal = nextTotal,
                khatmahReadTodayPages = nextToday
            )
        }
        val target = updated.khatmahDailyTargetPages
        val msg = when {
            updated.khatmahCompletedTotal >= 604 -> appContext.getString(R.string.msg_khatmah_completed)
            updated.khatmahReadTodayPages == target -> appContext.getString(R.string.msg_khatmah_daily_done, target)
            else -> appContext.getString(R.string.msg_khatmah_page_logged, updated.khatmahReadTodayPages, target)
        }
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun resetKhatmahProgress() {
        settingsRepository.update { it.copy(khatmahCompletedTotal = 0, khatmahReadTodayPages = 0) }
        _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_khatmah_reset)) }
    }

    fun clearSnackbar() = _uiState.update { it.copy(snackbarMessage = null) }

    override fun onCleared() {
        mushafAudioPlayer.stop()
        super.onCleared()
    }
}
