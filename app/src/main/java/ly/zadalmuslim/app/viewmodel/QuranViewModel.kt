package ly.zadalmuslim.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.data.NusukSettingsSnapshot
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
 * Feature ViewModel owning Mushaf pages, offline Quran DB search/bookmarks,
 * khatmah progress, recitation playback, and offline recitation storage.
 */
class QuranViewModel(
    private val appContext: Context,
    private val prefs: NusukPreferences,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<NusukUiState>,
    private val updateSettings: ((NusukSettingsSnapshot) -> NusukSettingsSnapshot) -> Unit
) : ViewModel() {

    private val quranRepository = QuranRepository.getInstance(appContext)
    private val mushafAudioPlayer = MushafPageAudioPlayer()
    private var readerLoadJob: Job? = null
    private var ayahSearchJob: Job? = null

    fun initialize() {
        observeQuranFlows()
        observeAudioFlows()
        initQuranLocalDatabase()
    }

    private fun observeAudioFlows() {
        scope.launch {
            mushafAudioPlayer.state.collect { audioState ->
                uiState.update { it.copy(mushafAudioState = audioState) }
            }
        }
        scope.launch {
            RecitationAudioRepository.downloadStates.collect { recStates ->
                uiState.update { it.copy(recitationDownloadStates = recStates) }
            }
        }
    }

    private fun observeQuranFlows() {
        scope.launch {
            quranRepository.sourceMeta.collect { meta ->
                uiState.update { it.copy(quranSourceMeta = meta) }
            }
        }
        scope.launch {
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
                    uiState.update { it.copy(surahList = mapped) }
                }
            }
        }
        scope.launch {
            quranRepository.bookmarksFlow.collect { list ->
                uiState.update { it.copy(quranBookmarks = list) }
            }
        }
        scope.launch {
            quranRepository.readingProgressFlow.collect { progress ->
                uiState.update { it.copy(readingProgress = progress) }
            }
        }
    }

    private fun initQuranLocalDatabase() {
        scope.launch(Dispatchers.IO) {
            val meta = runCatching { quranRepository.ensureInitialized() }
                .getOrDefault(QuranTextSourceMeta())
            val qariId = uiState.value.settings.qariId
            runCatching { RecitationAudioRepository.refreshLocalStates(appContext, qariId) }
            val progress = runCatching { quranRepository.getReadingProgress() }.getOrNull()
            val initialSurah = progress?.surahNumber?.coerceIn(1, 114) ?: 1
            val initialAyahs = if (meta.isLoaded) {
                runCatching { quranRepository.getAyahsBySurah(initialSurah) }.getOrDefault(emptyList())
            } else emptyList()
            val dbSize = runCatching { quranRepository.getDatabaseSizeBytes() }.getOrDefault(0L)
            val recItems = runCatching { RecitationAudioRepository.getDownloadedEntries(appContext) }.getOrDefault(emptyList())
            val recTotal = runCatching { RecitationAudioRepository.getTotalRecitationsSizeBytes(appContext) }.getOrDefault(0L)
            uiState.update {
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
        updateSettings { it.copy(currentPage = safePage) }
    }

    fun saveBookmarkCurrentPage() {
        val page = uiState.value.settings.currentPage
        updateSettings { it.copy(bookmarkPage = page) }
        uiState.update {
            it.copy(snackbarMessage = appContext.getString(R.string.msg_bookmark_saved_page, page))
        }
    }

    fun goToBookmarkedPage() {
        goToMushafPage(uiState.value.settings.bookmarkPage)
    }

    fun updateSurahSearch(query: String) {
        uiState.update { it.copy(surahSearchQuery = query) }
        ayahSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            uiState.update { it.copy(ayahSearchHits = emptyList()) }
            return
        }
        ayahSearchJob = scope.launch {
            delay(180L)
            val hits = runCatching {
                quranRepository.searchAyahsOffline(trimmed, limit = 60)
            }.getOrDefault(emptyList())
            uiState.update { it.copy(ayahSearchHits = hits) }
        }
    }

    fun openSurahInReader(surahNumber: Int, targetAyah: Int = 1) {
        val safeSurah = surahNumber.coerceIn(1, 114)
        val safeAyah = targetAyah.coerceAtLeast(1)
        val startPage = NusukCatalog.surahStartPages.getOrElse(safeSurah - 1) { 1 }
        uiState.update {
            it.copy(
                activeReaderSurahNumber = safeSurah,
                activeReaderTargetAyah = safeAyah
            )
        }
        readerLoadJob?.cancel()
        readerLoadJob = scope.launch {
            val ayahs = runCatching { quranRepository.getAyahsBySurah(safeSurah) }
                .getOrDefault(emptyList())
            val resolvedPage = ayahs.firstOrNull { it.numberInSurah == safeAyah }?.page?.takeIf { it > 0 }
                ?: startPage
            uiState.update {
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
        scope.launch {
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
        scope.launch {
            val added = runCatching {
                quranRepository.toggleBookmark(
                    surahNumber = surahNumber,
                    surahNameAr = surahNameAr,
                    ayahNumber = ayahNumber,
                    page = page
                )
            }.getOrNull() ?: return@launch
            uiState.update {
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
        scope.launch {
            runCatching { quranRepository.removeBookmarkById(id) }
            uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_bookmark_deleted)) }
        }
    }

    fun setQuranFontSize(sizeSp: Int) {
        updateSettings { it.copy(quranFontSizeSp = sizeSp.coerceIn(16, 40)) }
    }

    fun setQuranFontFamily(familyId: String) {
        val safe = if (familyId == "ibm_plex") "ibm_plex" else "amiri"
        updateSettings { it.copy(quranFontFamilyId = safe) }
    }

    fun setShowMushafStorage(show: Boolean) {
        uiState.update { it.copy(showMushafStorage = show) }
        if (show) refreshMushafStorageInfo()
    }

    fun refreshMushafStorageInfo() {
        scope.launch(Dispatchers.IO) {
            val dbSize = runCatching { quranRepository.getDatabaseSizeBytes() }.getOrDefault(0L)
            val recItems = runCatching { RecitationAudioRepository.getDownloadedEntries(appContext) }
                .getOrDefault(emptyList())
            val recTotal = runCatching { RecitationAudioRepository.getTotalRecitationsSizeBytes(appContext) }
                .getOrDefault(0L)
            uiState.update {
                it.copy(
                    quranDbSizeBytes = dbSize,
                    downloadedRecitations = recItems,
                    totalRecitationsSizeBytes = recTotal
                )
            }
        }
    }

    fun toggleSurahRecitation(surahNumber: Int, surahNameAr: String) {
        val audioState = uiState.value.mushafAudioState
        val qariId = uiState.value.settings.qariId
        if (audioState.isPlaying && audioState.activeSurahNumber == surahNumber && audioState.activeQariId == qariId) {
            mushafAudioPlayer.stop()
            return
        }
        scope.launch {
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
                    uiState.update { it.copy(snackbarMessage = errMsg) }
                }
            }
        }
    }

    fun downloadSurahRecitation(surahNumber: Int) {
        val qariId = uiState.value.settings.qariId
        val entry = RecitationManifestRepository.findEntry(appContext, qariId, surahNumber)
        if (!RecitationManifestRepository.isValidHttpsUrl(entry.audioUrl)) {
            uiState.update {
                it.copy(snackbarMessage = appContext.getString(R.string.msg_recitation_no_https))
            }
            return
        }
        val wifiOnly = uiState.value.settings.downloadOnWifiOnly
        RecitationDownloadWorker.enqueueDownload(appContext, qariId, surahNumber, wifiOnly)
        uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_recitation_download_queued)) }
    }

    fun pauseSurahRecitationDownload(surahNumber: Int) {
        RecitationAudioRepository.pauseDownload(uiState.value.settings.qariId, surahNumber)
    }

    fun cancelSurahRecitationDownload(surahNumber: Int) {
        RecitationDownloadWorker.cancelDownload(appContext, uiState.value.settings.qariId, surahNumber)
        refreshMushafStorageInfo()
    }

    fun deleteSurahRecitation(qariId: String, surahNumber: Int) {
        scope.launch(Dispatchers.IO) {
            val deleted = RecitationAudioRepository.deleteRecitation(appContext, qariId, surahNumber)
            refreshMushafStorageInfo()
            uiState.update {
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
        scope.launch(Dispatchers.IO) {
            val count = RecitationAudioRepository.deleteAllRecitations(appContext)
            refreshMushafStorageInfo()
            uiState.update {
                it.copy(snackbarMessage = appContext.getString(R.string.msg_recitations_deleted_all, count))
            }
        }
    }

    fun selectMushafEdition(edition: MushafEdition) {
        updateSettings { it.copy(mushafEditionId = edition.id) }
    }

    fun selectQari(qariId: String) {
        updateSettings { it.copy(qariId = qariId) }
        scope.launch(Dispatchers.IO) {
            RecitationAudioRepository.refreshLocalStates(appContext, qariId)
        }
    }

    fun togglePageAudioPlayback() {
        if (uiState.value.mushafAudioState.isPlaying) {
            mushafAudioPlayer.stop()
            return
        }
        val page = uiState.value.settings.currentPage
        val surahNumber = NusukCatalog.surahStartPages
            .indexOfLast { it <= page }
            .let { if (it >= 0) it + 1 else 1 }
        val surahName = NusukCatalog.defaultSurahList
            .firstOrNull { it.number == surahNumber }?.nameAr ?: "سورة $surahNumber"
        toggleSurahRecitation(surahNumber, surahName)
    }

    fun setKhatmahTargetDays(days: Int) {
        updateSettings { it.copy(khatmahTargetDays = days.coerceIn(7, 365)) }
    }

    fun markCurrentMushafPageRead() {
        val updated = prefs.update { snapshot ->
            val nextTotal = (snapshot.khatmahCompletedTotal + 1).coerceAtMost(604)
            val nextToday = snapshot.khatmahReadTodayPages + 1
            snapshot.copy(
                khatmahCompletedTotal = nextTotal,
                khatmahReadTodayPages = nextToday
            )
        }
        uiState.update { state ->
            val target = updated.khatmahDailyTargetPages
            val msg = when {
                updated.khatmahCompletedTotal >= 604 -> appContext.getString(R.string.msg_khatmah_completed)
                updated.khatmahReadTodayPages == target -> appContext.getString(R.string.msg_khatmah_daily_done, target)
                else -> appContext.getString(R.string.msg_khatmah_page_logged, updated.khatmahReadTodayPages, target)
            }
            state.copy(settings = updated, snackbarMessage = msg)
        }
    }

    fun resetKhatmahProgress() {
        updateSettings { it.copy(khatmahCompletedTotal = 0, khatmahReadTodayPages = 0) }
        uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_khatmah_reset)) }
    }

    fun release() {
        mushafAudioPlayer.stop()
    }
}
