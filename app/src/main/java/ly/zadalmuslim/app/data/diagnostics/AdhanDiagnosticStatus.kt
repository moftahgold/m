package ly.zadalmuslim.app.data.diagnostics

import android.content.Context
import androidx.annotation.StringRes
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.model.AdhanLogEntry
import org.json.JSONArray

/**
 * Stable, locale-independent status keys stored in [AdhanLogEntity.statusCode] so
 * diagnostic logs can be translated at display time when the user switches device language.
 * Legacy rows with `statusCode == null` continue to render their stored `audioStatus` verbatim.
 */
enum class AdhanDiagnosticStatus(
    val code: String,
    @StringRes val resId: Int
) {
    WAITING_2M("WAITING_2M", R.string.scheduler_waiting_2m),
    WAITING_5S("WAITING_5S", R.string.scheduler_waiting_5s),
    WAITING_MODE("WAITING_MODE", R.string.scheduler_waiting_mode),
    RESTORED_AFTER_REBOOT("RESTORED_AFTER_REBOOT", R.string.scheduler_restored_after_reboot),
    BOOT_RESCHEDULE_FAILED("BOOT_RESCHEDULE_FAILED", R.string.boot_reschedule_failed_status),
    FGS_FAILED("FGS_FAILED", R.string.service_fgs_failed_status),
    AUDIO_STARTED_LOCAL_MUTED("AUDIO_STARTED_LOCAL_MUTED", R.string.service_audio_started_local_muted),
    AUDIO_STARTED_LOCAL("AUDIO_STARTED_LOCAL", R.string.service_audio_started_local),
    AUDIO_STARTED_MUTED("AUDIO_STARTED_MUTED", R.string.service_audio_started_muted),
    AUDIO_STARTED_DEFAULT_ADHAN("AUDIO_STARTED_DEFAULT_ADHAN", R.string.service_audio_started_default_adhan),
    AUDIO_STARTED_FALLBACK_ALARM("AUDIO_STARTED_FALLBACK_ALARM", R.string.service_audio_started_fallback_alarm),
    AUDIO_STARTED_EMERGENCY("AUDIO_STARTED_EMERGENCY", R.string.service_audio_started_emergency),
    AUDIO_MUTED("AUDIO_MUTED", R.string.service_audio_muted),
    AUDIO_FAILED("AUDIO_FAILED", R.string.service_audio_failed),
    FALLBACK_NOT_DOWNLOADED("FALLBACK_NOT_DOWNLOADED", R.string.adhan_fb_not_downloaded),
    FALLBACK_SIZE_MISMATCH("FALLBACK_SIZE_MISMATCH", R.string.adhan_fb_size_mismatch),
    FALLBACK_HASH_MISMATCH("FALLBACK_HASH_MISMATCH", R.string.adhan_fb_hash_mismatch),
    FALLBACK_PLAYBACK_ERROR("FALLBACK_PLAYBACK_ERROR", R.string.adhan_fb_playback_error),
    FALLBACK_OUT_OF_SCOPE("FALLBACK_OUT_OF_SCOPE", R.string.adhan_fb_out_of_scope),
    FALLBACK_BUNDLED_MISSING("FALLBACK_BUNDLED_MISSING", R.string.adhan_fb_bundled_missing);

    companion object {
        private val byCode = entries.associateBy { it.code }

        fun fromCode(code: String?): AdhanDiagnosticStatus? =
            code?.let { byCode[it] }

        fun encodeArgs(args: List<String>): String? =
            if (args.isEmpty()) null else JSONArray(args).toString()

        fun decodeArgs(encoded: String?): List<String> {
            if (encoded.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(encoded)
                List(arr.length()) { idx -> arr.optString(idx, "") }
            }.getOrDefault(emptyList())
        }

        /**
         * Best-effort mapping of formatted status strings (Arabic or English) produced by
         * existing schedulers/services into stable keys without modifying alarm logic.
         */
        fun inferFromText(raw: String?): Pair<String, String?>? {
            val text = raw?.trim().orEmpty()
            if (text.isEmpty()) return null
            return when {
                text == "في انتظار التنفيذ (كل دقيقتين)" || text == "Waiting to run (every 2 minutes)" ->
                    WAITING_2M.code to null
                text == "في انتظار التنفيذ (اختبار 5 ث)" || text == "Waiting to run (5s test)" ->
                    WAITING_5S.code to null
                text == "تمت الاستعادة بعد إعادة التشغيل (وضع التشخيص)" || text == "Restored after reboot (diagnostic mode)" ->
                    RESTORED_AFTER_REBOOT.code to null
                text == "فشل إعادة الجدولة بعد الإقلاع" || text == "Failed to reschedule after reboot" ->
                    BOOT_RESCHEDULE_FAILED.code to null
                text == "لم يبدأ الصوت (فشل بدء الخدمة الأمامية — إشعار طوارئ غير مضمون)" ||
                    text == "Audio did not start (foreground service failed — emergency notification not guaranteed)" ->
                    FGS_FAILED.code to null
                text == "صامت (مستوى الصوت 0%)" || text == "Muted (volume 0%)" ->
                    AUDIO_MUTED.code to null
                text == "فشل تشغيل الصوت" || text == "Audio playback failed" ->
                    AUDIO_FAILED.code to null
                else -> null
            }
        }

        fun formatForDisplay(context: Context, entry: AdhanLogEntry): String {
            val status = fromCode(entry.statusCode)
            if (status == null) {
                return entry.audioStatus.orEmpty()
            }
            val args = decodeArgs(entry.statusArgs)
            return runCatching {
                when (args.size) {
                    0 -> context.getString(status.resId)
                    else -> {
                        val typedArgs: Array<Any> = args.map { arg ->
                            arg.toIntOrNull() ?: arg
                        }.toTypedArray()
                        context.getString(status.resId, *typedArgs)
                    }
                }
            }.getOrElse {
                entry.audioStatus.orEmpty()
            }
        }
    }
}
