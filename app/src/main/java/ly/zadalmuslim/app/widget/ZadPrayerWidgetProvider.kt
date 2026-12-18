package ly.zadalmuslim.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.RemoteViews
import ly.zadalmuslim.app.MainActivity
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.model.HijriDateInfo
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.util.OfflinePrayerCalculator
import ly.zadalmuslim.app.util.PrayerTimeFormatter

class ZadPrayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { appWidgetId ->
            updateSingleWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == Intent.ACTION_TIME_CHANGED ||
            intent.action == Intent.ACTION_TIMEZONE_CHANGED ||
            intent.action == Intent.ACTION_DATE_CHANGED
        ) {
            runCatching { AlarmScheduler.rescheduleAll(context) }
                .onFailure { err -> Log.w("ZadAlarm", "ZadPrayerWidgetProvider: rescheduleAll failed", err) }
            requestUpdate(context)
        }
    }

    companion object {
        fun requestUpdate(context: Context) {
            runCatching {
                val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
                val componentName = ComponentName(context, ZadPrayerWidgetProvider::class.java)
                val ids = appWidgetManager.getAppWidgetIds(componentName)
                ids.forEach { id ->
                    updateSingleWidget(context, appWidgetManager, id)
                }
            }.onFailure { err ->
                Log.w("ZadAlarm", "ZadPrayerWidgetProvider.requestUpdate failed", err)
            }
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val prefs = NusukPreferences(context)
            val settings = prefs.load()
            val settingsTz = settings.resolvedTimeZone()
            val nowMillis = System.currentTimeMillis()
            val cached = prefs.loadCachedTimings(nowMillis = nowMillis, timeZone = settingsTz)

            val views = RemoteViews(context.packageName, R.layout.widget_nusuk_prayer)
            views.setTextViewText(R.id.widget_city_text, "زاد المسلم • ${settings.cityNameAr}")

            val matchingCache = cached?.takeIf { it.matches(settings, settingsTz.id) }
            val hijriText = if (matchingCache != null && matchingCache.hijriDay.isNotBlank()) {
                val rawHijri = HijriDateInfo(
                    day = matchingCache.hijriDay,
                    monthAr = matchingCache.hijriMonth,
                    year = matchingCache.hijriYear,
                    weekdayAr = matchingCache.weekdayAr,
                    monthNumber = matchingCache.hijriMonthNumber
                )
                OfflinePrayerCalculator.adjustHijriDate(
                    raw = rawHijri,
                    hijriOffsetDays = settings.hijriOffsetDays,
                    fallbackNowMillis = nowMillis,
                    timeZone = settingsTz
                ).formatted.ifBlank { matchingCache.gregorianDate }
            } else {
                OfflinePrayerCalculator.calculateTodayHijri(
                    nowMillis = nowMillis,
                    hijriOffsetDays = settings.hijriOffsetDays,
                    timeZone = settingsTz
                ).formatted
            }
            views.setTextViewText(R.id.widget_hijri_text, hijriText)

            val effectiveTimings = matchingCache?.timings?.takeIf { it.isNotEmpty() }
                ?: OfflinePrayerCalculator.calculateToday(
                    latitude = settings.latitude,
                    longitude = settings.longitude,
                    methodId = settings.methodId,
                    calendar = java.util.Calendar.getInstance(settingsTz).apply { timeInMillis = nowMillis },
                    asrSchool = settings.asrSchool,
                    hijriOffsetDays = settings.hijriOffsetDays
                )

            val computed = PrayerTimeFormatter.computeSchedule(
                timings = effectiveTimings,
                nowMillis = nowMillis,
                use24Hour = settings.use24HourFormat,
                offsets = settings.prayerTimeOffsets,
                timeZone = settingsTz
            )
            val nextItem = computed.items.firstOrNull { it.isNext }
            views.setTextViewText(
                R.id.widget_next_prayer_label,
                "الصلاة القادمة: ${computed.nextPrayerNameAr} (${computed.nextPrayerRemaining})"
            )
            views.setTextViewText(
                R.id.widget_next_prayer_time,
                nextItem?.displayTime ?: "--:--"
            )

            val strip = computed.items
                .filter { it.key != PrayerKey.SUNRISE }
                .joinToString("  •  ") { "${it.key.nameAr} ${it.displayTime}" }
            views.setTextViewText(R.id.widget_prayers_strip, strip)

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
