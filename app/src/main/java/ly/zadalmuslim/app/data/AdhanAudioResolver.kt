package ly.zadalmuslim.app.data

import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticStatus
import ly.zadalmuslim.app.model.MuezzinDownloadInfo
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.PrayerKey
import java.io.File

sealed class AdhanAudioSource {
    data class DownloadedFile(
        val muezzin: MuezzinDownloadInfo,
        val file: File
    ) : AdhanAudioSource()

    data class BundledRaw(
        val muezzinId: String,
        val rawResId: Int
    ) : AdhanAudioSource()

    data object SystemAlarm : AdhanAudioSource()
}

data class AdhanAudioValidation(
    val isValid: Boolean,
    val file: File? = null,
    val failureReason: AdhanDiagnosticStatus? = null,
    val detail: String = ""
)

data class AdhanResolutionResult(
    val source: AdhanAudioSource,
    val fallbackReasons: List<AdhanDiagnosticStatus> = emptyList(),
    val chainSummary: String = ""
)

/**
 * Single deterministic, unit-testable Adhan audio selector implementing the strict fallback chain:
 *  1) Prayer-specific muezzin (if valid & supports [prayerKey])
 *  2) Selected default muezzin (if bundled & available, OR downloaded & valid & supports [prayerKey])
 *  3) Matching available bundled raw Adhan from manifest (scope-specific e.g. FAJR_ONLY, then ALL)
 *  4) System alarm tone (`system_alarm`) strictly as the last resort.
 *
 * Never jumps straight from a missing/invalid file to `system_alarm` when a bundled Adhan exists.
 */
object AdhanAudioResolver {

    fun resolve(
        prayerKey: PrayerKey?,
        prayerSpecificMuezzin: MuezzinDownloadInfo?,
        selectedDefaultMuezzin: MuezzinDownloadInfo?,
        validateDownloaded: (MuezzinDownloadInfo) -> AdhanAudioValidation,
        rawResLookup: (String) -> Int,
        manifestMuezzins: List<MuezzinDownloadInfo> = NusukCatalog.muezzins
    ): AdhanResolutionResult {
        val reasons = mutableListOf<AdhanDiagnosticStatus>()
        val chain = mutableListOf<String>()

        fun tryCandidate(info: MuezzinDownloadInfo?): AdhanAudioSource? {
            if (info == null) return null
            if (info.id == AdhanManifestRepository.LEGACY_SYSTEM_ALARM_ID) return null
            if (!info.supportsPrayer(prayerKey)) {
                reasons.add(AdhanDiagnosticStatus.FALLBACK_OUT_OF_SCOPE)
                chain.add("${info.id}(OUT_OF_SCOPE)")
                return null
            }
            if (AdhanManifestRepository.isBundledEntry(info)) {
                val resId = AdhanManifestRepository.resolveBundledRawResId(info.id, manifestMuezzins, rawResLookup)
                if (resId != 0) {
                    chain.add("raw:${info.id}")
                    return AdhanAudioSource.BundledRaw(info.id, resId)
                }
                reasons.add(AdhanDiagnosticStatus.FALLBACK_BUNDLED_MISSING)
                chain.add("${info.id}(BUNDLED_MISSING)")
                return null
            }
            if (info.isDefault || AdhanManifestRepository.isBuiltInDefaultId(info.id)) return null
            val check = validateDownloaded(info)
            val file = check.file
            if (check.isValid && file != null) {
                chain.add("file:${info.id}")
                return AdhanAudioSource.DownloadedFile(info, file)
            }
            val reason = check.failureReason ?: AdhanDiagnosticStatus.FALLBACK_NOT_DOWNLOADED
            reasons.add(reason)
            chain.add("${info.id}(${reason.code})")
            return null
        }

        // Step 1: Prayer-specific muezzin (if distinct from default)
        if (prayerSpecificMuezzin != null && prayerSpecificMuezzin.id != selectedDefaultMuezzin?.id) {
            tryCandidate(prayerSpecificMuezzin)?.let {
                return AdhanResolutionResult(it, reasons, chain.joinToString(" → "))
            }
        }

        // Step 2: Selected default muezzin (explicit system_alarm, bundled raw, or downloadable)
        if (selectedDefaultMuezzin?.id == AdhanManifestRepository.LEGACY_SYSTEM_ALARM_ID) {
            chain.add("system_alarm(EXPLICIT)")
            return AdhanResolutionResult(AdhanAudioSource.SystemAlarm, reasons, chain.joinToString(" → "))
        }
        if (selectedDefaultMuezzin != null) {
            tryCandidate(selectedDefaultMuezzin)?.let {
                return AdhanResolutionResult(it, reasons, chain.joinToString(" → "))
            }
        }

        // Step 3: Matching available bundled raw Adhan from manifest (scope-matching first, then general ALL)
        val availableBundled = AdhanManifestRepository.getAvailableBundledMuezzins(
            muezzins = manifestMuezzins,
            prayerKey = prayerKey,
            rawResLookup = rawResLookup
        )
        availableBundled.firstOrNull()?.let { (info, resId) ->
            chain.add("raw:${info.id}")
            return AdhanResolutionResult(
                source = AdhanAudioSource.BundledRaw(info.id, resId),
                fallbackReasons = reasons,
                chainSummary = chain.joinToString(" → ")
            )
        }

        // Step 4: Last resort — system alarm tone
        reasons.add(AdhanDiagnosticStatus.FALLBACK_BUNDLED_MISSING)
        chain.add("bundled(MISSING)")
        chain.add("system_alarm")
        return AdhanResolutionResult(
            source = AdhanAudioSource.SystemAlarm,
            fallbackReasons = reasons,
            chainSummary = chain.joinToString(" → ")
        )
    }

    fun mapCacheFailureReason(detail: String): AdhanDiagnosticStatus {
        val lower = detail.lowercase()
        return when {
            lower.contains("sha") || lower.contains("بصمة") || lower.contains("هاش") ->
                AdhanDiagnosticStatus.FALLBACK_HASH_MISMATCH
            lower.contains("size") || lower.contains("حجم") ->
                AdhanDiagnosticStatus.FALLBACK_SIZE_MISMATCH
            else -> AdhanDiagnosticStatus.FALLBACK_NOT_DOWNLOADED
        }
    }
}
