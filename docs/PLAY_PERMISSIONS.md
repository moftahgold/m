# Google Play Permissions & Foreground Services Justification

App: **زاد المسلم (Zad Al-Muslim)**  
Package: `ly.zadalmuslim.app`

This document maps every sensitive or restricted Android permission and foreground service declaration to its user-facing core feature and graceful fallback behavior when denied.

---

## 1. `SCHEDULE_EXACT_ALARM`
- **Core Purpose:** Triggering daily Islamic prayer Adhan alarms at the exact astronomical minute required for religious observance (Fajr, Dhuhr, Asr, Maghrib, Isha).
- **User Benefit:** Delayed notifications undermine the primary purpose of an Adhan alarm clock.
- **Fallback When Denied:** `AlarmScheduler` automatically falls back to `setAndAllowWhileIdle(...)` (inexact alarm) and shows an actionable status notice in Settings without crashing or dropping scheduled prayers.

## 2. `USE_FULL_SCREEN_INTENT`
- **Core Purpose:** Displaying the full-screen incoming Adhan alarm UI (`AdhanAlarmActivity`) over the lock screen when a prayer time arrives so the user can see the prayer name and stop/silence the Adhan immediately.
- **Play Policy Category:** Alarm / Clock core functionality.
- **Fallback When Denied:** Falls back to a high-priority `CATEGORY_ALARM` notification with sound and stop action (`CHANNEL_ADHAN_FALLBACK`).

## 3. `SYSTEM_ALERT_WINDOW`
- **Core Purpose:** Optional floating Adhkar reminder bubble (`FloatingBubbleService`) that users can explicitly enable in Settings to show morning/evening remembrance reminders over other apps.
- **User Control:** Disabled by default / gated behind an explicit user prompt. Users are never blocked from using prayer times, Quran, Qibla, or Adhkar without it.
- **Fallback When Denied:** `AlarmReceiver.postAdhkarFallbackNotification(...)` posts a standard high-priority notification to `CHANNEL_ADHKAR_REMINDERS`.

## 4. `FOREGROUND_SERVICE_MEDIA_PLAYBACK` (`AdhanAlarmService`)
- **Core Purpose:** Playing the selected Adhan audio file (or local fallback alarm tone) reliably when a scheduled prayer alarm fires, with an ongoing notification offering stop controls.
- **Lifecycle:** Started strictly when a scheduled prayer/test alarm fires and stops automatically when playback completes or when dismissed.

## 5. `FOREGROUND_SERVICE_SPECIAL_USE` (`FloatingBubbleService`)
- **Declared Subtype:** `Displays a sticky floating Adhkar reminder bubble over the screen until tapped by the user`
- **Core Purpose:** Hosts the optional user-enabled floating overlay window for morning/evening Adhkar reminders until dismissed or tapped.
- **Fallback When Denied:** Not started when overlay permission is missing; standard notification is used instead.

## 6. `ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION`
- **Core Purpose:** Computing accurate local prayer times, Qibla bearing relative to the Kaaba, and searching nearby mosques on demand.
- **No Background Location:** `ACCESS_BACKGROUND_LOCATION` is **not** declared or requested.
- **Fallback When Denied:** Users can select from built-in city presets or search cities manually.

## 7. `POST_NOTIFICATIONS`
- **Core Purpose:** Delivering Adhan alarm notifications, pre-prayer reminders, Friday Surah Al-Kahf reminders, and Adhkar notifications on Android 13+.
- **Fallback When Denied:** The app continues operating offline (Quran reader, Qibla, Tasbih, timetable display) and surfaces permission status in Settings.

## 8. `RECEIVE_BOOT_COMPLETED` / `WAKE_LOCK`
- **Core Purpose:** Re-registering the 7-day prayer alarms after device reboot, package update, time change, or timezone change without requiring the user to reopen the app.
- **Offline Guarantee:** `BootReceiver` performs zero network calls during boot recovery.

## 9. `INTERNET` / `ACCESS_NETWORK_STATE`
- **Core Purpose:** Optional manual downloads of Quran recitations, Adhan audio files, Mushaf page images, city search (Nominatim), and nearby mosques (Overpass / Nominatim).
- **Offline Guarantee:** Prayer times, Adhan alarms, Quran text (full 114 surahs bundled), Adhkar, Tasbih, and Qibla compass all work fully offline.

## 10. `VIBRATE`
- **Core Purpose:** Optional tactile feedback for the Tasbih counter and incoming Adhan alarm notification.
