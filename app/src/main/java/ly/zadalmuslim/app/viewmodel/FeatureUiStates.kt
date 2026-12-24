package ly.zadalmuslim.app.viewmodel

import android.content.IntentSender
import ly.zadalmuslim.app.data.MuezzinDownloadState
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
import ly.zadalmuslim.app.model.PermissionAuditState
import ly.zadalmuslim.app.model.PrayerUiItem
import ly.zadalmuslim.app.model.SurahIndexItem
import ly.zadalmuslim.app.network.GlobalPlaceResult
import ly.zadalmuslim.app.util.MushafAudioState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class PendingAdhanTestKind {
    TEST_5S,
    TEST_ALL_2M,
    TEST_ALL_2M_REBOOT
}

data class MissingMuezzinTestPrompt(
    val muezzinId: String,
    val muezzinNameAr: String,
    val reasonLabel: String,
    val testKind: PendingAdhanTestKind
)

data class PrayerUiState(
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
    val diagnosticSummaryText: String = "",
    val lastBootReceiptSummary: String = "",
    val adhanLogs: List<AdhanLogEntry> = emptyList(),
    val missingMuezzinTestPrompt: MissingMuezzinTestPrompt? = null,
    val snackbarMessage: String? = null
)

data class QuranUiState(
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
    val snackbarMessage: String? = null
)

data class SettingsUiState(
    val isPreviewingAdhan: Boolean = false,
    val isPreviewLoadingAdhan: Boolean = false,
    val previewingMuezzinId: String? = null,
    val selectedPreviewMuezzinId: String? = null,
    val previewErrorMessage: String? = null,
    val pendingConfirmDownloadMuezzin: MuezzinDownloadInfo? = null,
    val muezzinCatalog: List<MuezzinDownloadInfo> = NusukCatalog.muezzins,
    val muezzinDownloadStates: Map<String, MuezzinDownloadState> = emptyMap(),
    val pendingDefaultMuezzinId: String? = null,
    val permissionAudit: PermissionAuditState = PermissionAuditState(),
    val showPermissionsOnboardingDialog: Boolean = false,
    val showOemGuideDialog: Boolean = false,
    val snackbarMessage: String? = null
)

data class QiblaUiState(
    val qiblaBearingDeg: Double = 109.0,
    val distanceToKaabaKm: Double = 2850.0,
    val compassAzimuthDeg: Float? = null,
    val hasCompassSensor: Boolean = false,
    val compassNeedsCalibration: Boolean = false,
    val magneticDeclinationDeg: Float = 0f,
    val isQiblaAligned: Boolean = false
)

enum class LocationFailure {
    PERMISSION_DENIED,
    PERMISSION_PERMANENTLY_DENIED,
    SERVICE_OFF,
    TIMEOUT,
    NO_FIX
}

data class LocationResolutionRequest(
    val id: Int,
    val intentSender: IntentSender
)

data class MosquesUiState(
    val isFetchingGps: Boolean = false,
    val gpsStatusMessage: String? = null,
    val locationFailure: LocationFailure? = null,
    val permissionPermanentlyDenied: Boolean = false,
    val showLocationServiceDialog: Boolean = false,
    val locationResolutionRequest: LocationResolutionRequest? = null,
    val pendingRetryOnResume: Boolean = false,
    val pendingOpenMapsAfterLocation: Boolean = false,
    val locationState: LocationState = LocationState(),
    val locationSearchQuery: String = "",
    val locationSearchResults: List<GlobalPlaceResult> = emptyList(),
    val isSearchingLocation: Boolean = false,
    val locationSearchError: String? = null,
    val permissionRequestTrigger: Int = 0,
    val openMapsRequestTrigger: Int = 0,
    val mapsErrorMessage: String? = null,
    val snackbarMessage: String? = null
)

data class TasbihUiState(
    val selectedAdhkarCategory: AdhkarCategory = AdhkarCategory.MORNING,
    val adhkarRemainingMap: Map<String, Int> = emptyMap(),
    val tasbihTargetReachedPulse: Int = 0,
    val snackbarMessage: String? = null
)
