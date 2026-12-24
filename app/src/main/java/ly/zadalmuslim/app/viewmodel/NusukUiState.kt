package ly.zadalmuslim.app.viewmodel

import ly.zadalmuslim.app.data.MuezzinDownloadState
import ly.zadalmuslim.app.data.NusukSettingsSnapshot
import ly.zadalmuslim.app.data.location.LocationState
import ly.zadalmuslim.app.data.quran.AyahEntity
import ly.zadalmuslim.app.data.quran.AyahSearchHit
import ly.zadalmuslim.app.data.quran.BookmarkEntity
import ly.zadalmuslim.app.data.quran.DownloadedRecitationItem
import ly.zadalmuslim.app.data.quran.QuranTextSourceMeta
import ly.zadalmuslim.app.data.quran.ReadingProgressEntity
import ly.zadalmuslim.app.data.quran.RecitationDownloadState
import ly.zadalmuslim.app.model.AdhanLogEntry
import ly.zadalmuslim.app.model.AdhkarCategory
import ly.zadalmuslim.app.model.HijriDateInfo
import ly.zadalmuslim.app.model.MuezzinDownloadInfo
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.NusukTab
import ly.zadalmuslim.app.model.PermissionAuditState
import ly.zadalmuslim.app.model.PrayerUiItem
import ly.zadalmuslim.app.model.SurahIndexItem
import ly.zadalmuslim.app.network.GlobalPlaceResult
import ly.zadalmuslim.app.util.MushafAudioState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class NusukUiState(
    val currentTab: NusukTab = NusukTab.PRAYER,
    val isMushafFullscreen: Boolean = false,
    val showTasbihStandalone: Boolean = false,
    val tasbihTargetReachedPulse: Int = 0,
    val settings: NusukSettingsSnapshot = NusukSettingsSnapshot(),
    val liveClockText: String = "",
    val prayerItems: List<PrayerUiItem> = emptyList(),
    val nextPrayerNameAr: String = "الفجر",
    val nextPrayerRemaining: String = "--:--:--",
    val hijriDate: HijriDateInfo = HijriDateInfo(),
    val gregorianDate: String = SimpleDateFormat("EEEE d MMMM yyyy", Locale.forLanguageTag("ar")).format(Date()),
    val isFridayToday: Boolean = Calendar.getInstance().get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY,
    val isLoadingPrayers: Boolean = false,
    val prayerError: String? = null,
    val lastTimingsUpdatedMillis: Long = 0L,
    val isUsingSavedCacheOffline: Boolean = false,
    val isPreviewingAdhan: Boolean = false,
    val isPreviewLoadingAdhan: Boolean = false,
    val previewingMuezzinId: String? = null,
    val selectedPreviewMuezzinId: String? = null,
    val previewErrorMessage: String? = null,
    val pendingConfirmDownloadMuezzin: MuezzinDownloadInfo? = null,
    val muezzinCatalog: List<MuezzinDownloadInfo> = NusukCatalog.muezzins,
    val muezzinDownloadStates: Map<String, MuezzinDownloadState> = emptyMap(),
    val pendingDefaultMuezzinId: String? = null,
    val surahList: List<SurahIndexItem> = NusukCatalog.defaultSurahList,
    val surahSearchQuery: String = "",
    val quranSourceMeta: QuranTextSourceMeta = QuranTextSourceMeta(),
    val activeReaderSurahNumber: Int = 1,
    val activeReaderTargetAyah: Int = 1,
    val activeReaderAyahs: List<AyahEntity> = emptyList(),
    val ayahSearchHits: List<AyahSearchHit> = emptyList(),
    val quranBookmarks: List<BookmarkEntity> = emptyList(),
    val readingProgress: ReadingProgressEntity? = null,
    val recitationDownloadStates: Map<String, RecitationDownloadState> = emptyMap(),
    val showMushafStorage: Boolean = false,
    val quranDbSizeBytes: Long = 0L,
    val totalRecitationsSizeBytes: Long = 0L,
    val downloadedRecitations: List<DownloadedRecitationItem> = emptyList(),
    val mushafAudioState: MushafAudioState = MushafAudioState(),
    val qiblaBearingDeg: Double = 109.0,
    val distanceToKaabaKm: Double = 2850.0,
    val compassAzimuthDeg: Float? = null,
    val hasCompassSensor: Boolean = false,
    val compassNeedsCalibration: Boolean = false,
    val magneticDeclinationDeg: Float = 0f,
    val isQiblaAligned: Boolean = false,
    val isFetchingGps: Boolean = false,
    val gpsStatusMessage: String? = null,
    val locationFailure: LocationFailure? = null,
    val permissionPermanentlyDenied: Boolean = false,
    val showLocationServiceDialog: Boolean = false,
    val locationState: LocationState = LocationState(),
    val mapsErrorMessage: String? = null,
    val locationSearchQuery: String = "",
    val locationSearchResults: List<GlobalPlaceResult> = emptyList(),
    val isSearchingLocation: Boolean = false,
    val locationSearchError: String? = null,
    val selectedAdhkarCategory: AdhkarCategory = AdhkarCategory.MORNING,
    val adhkarRemainingMap: Map<String, Int> = emptyMap(),
    val permissionAudit: PermissionAuditState = PermissionAuditState(),
    val diagnosticSummaryText: String = "",
    val lastBootReceiptSummary: String = "",
    val adhanLogs: List<AdhanLogEntry> = emptyList(),
    val missingMuezzinTestPrompt: MissingMuezzinTestPrompt? = null,
    val showPermissionsOnboardingDialog: Boolean = false,
    val showOemGuideDialog: Boolean = false,
    val snackbarMessage: String? = null
) {
    companion object {
        fun combine(
            currentTab: NusukTab,
            isMushafFullscreen: Boolean,
            showTasbihStandalone: Boolean,
            settings: NusukSettingsSnapshot,
            prayer: PrayerUiState,
            quran: QuranUiState,
            settingsUi: SettingsUiState,
            qibla: QiblaUiState,
            mosques: MosquesUiState,
            tasbih: TasbihUiState,
            snackbarMessage: String? = null
        ): NusukUiState = NusukUiState(
            currentTab = currentTab,
            isMushafFullscreen = isMushafFullscreen,
            showTasbihStandalone = showTasbihStandalone,
            tasbihTargetReachedPulse = tasbih.tasbihTargetReachedPulse,
            settings = settings,
            liveClockText = prayer.liveClockText,
            prayerItems = prayer.prayerItems,
            nextPrayerNameAr = prayer.nextPrayerNameAr,
            nextPrayerRemaining = prayer.nextPrayerRemaining,
            hijriDate = prayer.hijriDate,
            gregorianDate = prayer.gregorianDate,
            isFridayToday = prayer.isFridayToday,
            isLoadingPrayers = prayer.isLoadingPrayers,
            prayerError = prayer.prayerError,
            lastTimingsUpdatedMillis = prayer.lastTimingsUpdatedMillis,
            isUsingSavedCacheOffline = prayer.isUsingSavedCacheOffline,
            isPreviewingAdhan = settingsUi.isPreviewingAdhan,
            isPreviewLoadingAdhan = settingsUi.isPreviewLoadingAdhan,
            previewingMuezzinId = settingsUi.previewingMuezzinId,
            selectedPreviewMuezzinId = settingsUi.selectedPreviewMuezzinId,
            previewErrorMessage = settingsUi.previewErrorMessage,
            pendingConfirmDownloadMuezzin = settingsUi.pendingConfirmDownloadMuezzin,
            muezzinCatalog = settingsUi.muezzinCatalog,
            muezzinDownloadStates = settingsUi.muezzinDownloadStates,
            pendingDefaultMuezzinId = settingsUi.pendingDefaultMuezzinId,
            surahList = quran.surahList,
            surahSearchQuery = quran.surahSearchQuery,
            quranSourceMeta = quran.quranSourceMeta,
            activeReaderSurahNumber = quran.activeReaderSurahNumber,
            activeReaderTargetAyah = quran.activeReaderTargetAyah,
            activeReaderAyahs = quran.activeReaderAyahs,
            ayahSearchHits = quran.ayahSearchHits,
            quranBookmarks = quran.quranBookmarks,
            readingProgress = quran.readingProgress,
            recitationDownloadStates = quran.recitationDownloadStates,
            showMushafStorage = quran.showMushafStorage,
            quranDbSizeBytes = quran.quranDbSizeBytes,
            totalRecitationsSizeBytes = quran.totalRecitationsSizeBytes,
            downloadedRecitations = quran.downloadedRecitations,
            mushafAudioState = quran.mushafAudioState,
            qiblaBearingDeg = qibla.qiblaBearingDeg,
            distanceToKaabaKm = qibla.distanceToKaabaKm,
            compassAzimuthDeg = qibla.compassAzimuthDeg,
            hasCompassSensor = qibla.hasCompassSensor,
            compassNeedsCalibration = qibla.compassNeedsCalibration,
            magneticDeclinationDeg = qibla.magneticDeclinationDeg,
            isQiblaAligned = qibla.isQiblaAligned,
            isFetchingGps = mosques.isFetchingGps,
            gpsStatusMessage = mosques.gpsStatusMessage,
            locationFailure = mosques.locationFailure,
            permissionPermanentlyDenied = mosques.permissionPermanentlyDenied,
            showLocationServiceDialog = mosques.showLocationServiceDialog,
            locationState = mosques.locationState,
            mapsErrorMessage = mosques.mapsErrorMessage,
            locationSearchQuery = mosques.locationSearchQuery,
            locationSearchResults = mosques.locationSearchResults,
            isSearchingLocation = mosques.isSearchingLocation,
            locationSearchError = mosques.locationSearchError,
            selectedAdhkarCategory = tasbih.selectedAdhkarCategory,
            adhkarRemainingMap = tasbih.adhkarRemainingMap,
            permissionAudit = settingsUi.permissionAudit,
            diagnosticSummaryText = prayer.diagnosticSummaryText,
            lastBootReceiptSummary = prayer.lastBootReceiptSummary,
            adhanLogs = prayer.adhanLogs,
            missingMuezzinTestPrompt = prayer.missingMuezzinTestPrompt,
            showPermissionsOnboardingDialog = settingsUi.showPermissionsOnboardingDialog,
            showOemGuideDialog = settingsUi.showOemGuideDialog,
            snackbarMessage = snackbarMessage
                ?: mosques.snackbarMessage
                ?: settingsUi.snackbarMessage
                ?: prayer.snackbarMessage
                ?: quran.snackbarMessage
                ?: tasbih.snackbarMessage
        )
    }
}
