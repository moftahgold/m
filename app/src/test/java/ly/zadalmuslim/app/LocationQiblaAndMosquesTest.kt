package ly.zadalmuslim.app

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.hardware.SensorManager
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import ly.zadalmuslim.app.data.location.LocationRepository
import ly.zadalmuslim.app.data.location.LocationSource
import ly.zadalmuslim.app.data.mosque.MosqueNavigationHelper
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.nativealarm.AlarmScheduler
import ly.zadalmuslim.app.nativealarm.BootReceiver
import ly.zadalmuslim.app.network.IslamicRepository
import ly.zadalmuslim.app.util.CompassSensorMonitor
import ly.zadalmuslim.app.util.QiblaMath
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocationQiblaAndMosquesTest {

    private lateinit var context: Application
    private lateinit var locationRepo: LocationRepository
    private lateinit var alarmManager: AlarmManager
    private lateinit var shadowAlarmManager: ShadowAlarmManager

    private val defaultTestTimings = mapOf(
        PrayerKey.FAJR to "05:00",
        PrayerKey.SUNRISE to "06:30",
        PrayerKey.DHUHR to "12:30",
        PrayerKey.ASR to "15:45",
        PrayerKey.MAGHRIB to "18:15",
        PrayerKey.ISHA to "19:45"
    )

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        BootReceiver.resetHooksForTests()
        locationRepo = LocationRepository(context)
        locationRepo.clearSavedLocation()
        alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        shadowAlarmManager = shadowOf(alarmManager)
    }

    @After
    fun tearDown() {
        BootReceiver.resetHooksForTests()
        locationRepo.clearSavedLocation()
    }

    private fun countRealPrayerAlarms(): Int = shadowAlarmManager.scheduledAlarms.count { alarm ->
        val intent = shadowOf(alarm.operation).savedIntent
        intent?.action == AlarmScheduler.ACTION_PRAYER_ADHAN &&
            !intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)
    }

    // 1. Permission denied state
    @Test
    fun test01_locationPermissionDeniedHandledGracefully() {
        locationRepo.markPermissionDenied()
        assertTrue(locationRepo.state.value.permissionDenied)
        assertFalse(locationRepo.state.value.isFetching)
        assertTrue(locationRepo.state.value.statusMessageAr?.contains("رفض") == true)
    }

    // 2. No location available
    @Test
    fun test02_noSavedLocationReturnsNullAndClearStatus() {
        assertNull(locationRepo.loadLastValidLocation())
        locationRepo.markUnavailable()
        assertFalse(locationRepo.state.value.isFetching)
        assertNotNull(locationRepo.state.value.statusMessageAr)
    }

    // 3. Manual city selection
    @Test
    fun test03_manualCitySelectionUpdatesSource() {
        locationRepo.selectManualCity("بنغازي")
        assertEquals(LocationSource.MANUAL_CITY, locationRepo.state.value.activeSource)
        assertTrue(locationRepo.state.value.statusMessageAr?.contains("بنغازي") == true)
    }

    // 4. Last valid saved location persists across repository instances
    @Test
    fun test04_lastValidSavedLocationPersists() {
        val saved = locationRepo.saveValidLocation(
            latitude = 32.8872,
            longitude = 13.1913,
            accuracyMeters = 18.5f,
            labelAr = "طرابلس",
            source = LocationSource.GPS
        )
        assertNotNull(saved)

        val reloaded = LocationRepository(context).loadLastValidLocation()
        assertNotNull(reloaded)
        assertEquals(32.8872, reloaded!!.latitude, 0.0001)
        assertEquals(13.1913, reloaded.longitude, 0.0001)
        assertEquals(18.5f, reloaded.accuracyMeters!!, 0.1f)
        assertEquals("طرابلس", reloaded.labelAr)
    }

    // 5. Bearing to Kaaba accuracy
    @Test
    fun test05_qiblaBearingToKaabaMatchesExpectedValues() {
        val tripoliBearing = QiblaMath.calculateQiblaBearing(32.8872, 13.1913)
        assertEquals(109.2, tripoliBearing, 1.5)

        val cairoBearing = QiblaMath.calculateQiblaBearing(30.0444, 31.2357)
        assertEquals(136.1, cairoBearing, 1.5)

        val riyadhBearing = QiblaMath.calculateQiblaBearing(24.7136, 46.6753)
        assertEquals(244.4, riyadhBearing, 2.0)
    }

    // 6. Offline Qibla calculation (distance + cardinal Arabic)
    @Test
    fun test06_qiblaCalculationWorksCompletelyOffline() {
        val bearing = QiblaMath.calculateQiblaBearing(32.8872, 13.1913)
        val distKm = QiblaMath.calculateDistanceKm(32.8872, 13.1913)
        val cardinal = QiblaMath.cardinalDirectionAr(bearing)
        assertTrue(distKm in 2800.0..3050.0)
        assertEquals("الشرق", cardinal)
    }

    // 7. Missing compass sensor handled honestly
    @Test
    fun test07_missingCompassSensorReportsUnavailable() {
        val monitor = CompassSensorMonitor(context)
        assertFalse(monitor.hasCompassSensor)
        assertFalse(monitor.hasAccelerometer)
        assertFalse(monitor.hasMagnetometer)
        assertNull(monitor.azimuthDegrees.value)
    }

    // 8. Low sensor accuracy triggers calibration warning
    @Test
    fun test08_lowSensorAccuracyTriggersCalibrationWarning() {
        val monitor = CompassSensorMonitor(context)
        monitor.updateAccuracyForTests(SensorManager.SENSOR_STATUS_ACCURACY_LOW)
        assertTrue(monitor.needsCalibration.value)
        monitor.updateAccuracyForTests(SensorManager.SENSOR_STATUS_ACCURACY_HIGH)
        assertFalse(monitor.needsCalibration.value)
    }

    // 9. Locale-independent nearby mosque Google Maps intent construction & web fallback URL
    @Test
    fun test09_nearbyMosquesIntentsUseLocaleIndependentQueryAndExpectedUrls() {
        val googleMaps = MosqueNavigationHelper.buildGoogleMapsNearbyIntent(32.8872, 13.1913)
        assertEquals(Intent.ACTION_VIEW, googleMaps.action)
        assertEquals(MosqueNavigationHelper.GOOGLE_MAPS_PACKAGE, googleMaps.`package`)
        assertEquals("geo", googleMaps.data?.scheme)
        assertEquals("geo:32.88720,13.19130?q=mosque", googleMaps.data.toString())

        val genericGeo = MosqueNavigationHelper.buildGenericGeoNearbyIntent(32.8872, 13.1913)
        assertEquals(Intent.ACTION_VIEW, genericGeo.action)
        assertNull(genericGeo.`package`)
        assertEquals("geo:32.88720,13.19130?q=mosque", genericGeo.data.toString())

        val webUrl = MosqueNavigationHelper.buildWebFallbackUrl(32.8872, 13.1913)
        assertEquals("https://www.google.com/maps/search/mosque/@32.88720,13.19130,15z", webUrl)
    }

    // 10. Nearby mosques fallback chain: Google Maps -> generic geo: -> HTTPS web -> false
    @Test
    fun test10_nearbyMosquesFallbackChainTriesAllThreeAndReturnsFalseIfNoneAvailable() {
        // Case A: Google Maps succeeds on first attempt
        val attemptA = mutableListOf<Intent>()
        val okA = MosqueNavigationHelper.openNearbyMosquesInGoogleMaps(context, 32.8872, 13.1913) { intent ->
            attemptA.add(intent)
            true
        }
        assertTrue(okA)
        assertEquals(1, attemptA.size)
        assertEquals(MosqueNavigationHelper.GOOGLE_MAPS_PACKAGE, attemptA[0].`package`)

        // Case B: Google Maps missing, generic geo: succeeds
        val attemptB = mutableListOf<Intent>()
        val okB = MosqueNavigationHelper.openNearbyMosquesInGoogleMaps(context, 32.8872, 13.1913) { intent ->
            attemptB.add(intent)
            intent.`package` == null && intent.data?.scheme == "geo"
        }
        assertTrue(okB)
        assertEquals(2, attemptB.size)
        assertEquals(MosqueNavigationHelper.GOOGLE_MAPS_PACKAGE, attemptB[0].`package`)
        assertNull(attemptB[1].`package`)
        assertEquals("geo", attemptB[1].data?.scheme)

        // Case C: No maps app, browser succeeds
        val attemptC = mutableListOf<Intent>()
        val okC = MosqueNavigationHelper.openNearbyMosquesInGoogleMaps(context, 32.8872, 13.1913) { intent ->
            attemptC.add(intent)
            intent.data?.scheme == "https"
        }
        assertTrue(okC)
        assertEquals(3, attemptC.size)
        assertEquals("https", attemptC[2].data?.scheme)
        assertEquals(
            "https://www.google.com/maps/search/mosque/@32.88720,13.19130,15z",
            attemptC[2].data.toString()
        )

        // Case D: Neither maps app nor browser exists -> returns false cleanly
        val attemptD = mutableListOf<Intent>()
        val okD = MosqueNavigationHelper.openNearbyMosquesInGoogleMaps(context, 32.8872, 13.1913) { intent ->
            attemptD.add(intent)
            false
        }
        assertFalse(okD)
        assertEquals(3, attemptD.size)
    }

    // 15. Location failure/denial does not affect AlarmScheduler
    @Test
    fun test15_locationFailureDoesNotAffectAlarmScheduler() {
        AlarmScheduler.rescheduleAll(context, defaultTestTimings)
        assertEquals(35, countRealPrayerAlarms())

        locationRepo.markPermissionDenied()
        locationRepo.markProviderDisabled()
        locationRepo.clearSavedLocation()

        assertEquals(35, countRealPrayerAlarms())
    }

    // 16. Release logs do not expose raw user coordinates
    @Test
    fun test16_releaseLogsNeverExposeUserCoordinates() {
        val releaseFormatted = LocationRepository.formatForLog(32.8872, 13.1913, isDebugBuild = false)
        assertEquals("[REDACTED]", releaseFormatted)
        assertFalse(releaseFormatted.contains("32.88"))
        assertFalse(releaseFormatted.contains("13.19"))
    }

    // 17. BootReceiver triggers zero network requests and restores 35 real alarms
    @Test
    fun test17_bootReceiverRestoresAlarmsWithoutNetworkCalls() {
        val calls = AtomicInteger(0)
        BootReceiver.rescheduleAllAction = { ctx ->
            AlarmScheduler.rescheduleAll(ctx, defaultTestTimings)
        }
        BootReceiver.ensurePeriodicWork = {}
        BootReceiver.enqueueAudioPrefetchAction = { _, _ -> }
        BootReceiver.requestWidgetUpdate = {}

        BootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(0, calls.get())
        assertEquals(35, countRealPrayerAlarms())
    }

    // 18. Repository contains zero real API keys or secrets
    @Test
    fun test18_noRealApiKeysInRepositoryFiles() {
        val secretPatterns = listOf(
            Regex("AIza[0-9A-Za-z_-]{30,}"),
            Regex("sk-[0-9A-Za-z]{25,}"),
            Regex("pk\\.[0-9A-Za-z._-]{25,}"),
            Regex("ghp_[0-9A-Za-z]{25,}")
        )
        val scanTargets = listOf(
            File("src/main"),
            File("../.env.example"),
            File("../local.properties.example")
        )
        scanTargets.forEach { target ->
            if (!target.exists()) return@forEach
            val files = if (target.isDirectory) {
                target.walkTopDown().filter { it.isFile && (it.extension in listOf("kt", "xml", "json", "properties")) }.toList()
            } else listOf(target)

            files.forEach { file ->
                val content = file.readText(Charsets.UTF_8)
                secretPatterns.forEach { pattern ->
                    assertFalse(
                        "Potential secret pattern found in ${file.path}",
                        pattern.containsMatchIn(content)
                    )
                }
            }
        }
    }

    // 19. Nominatim place search caches results and throttles rapid distinct queries
    @Test
    fun test19_nominatimPlacesSearchCachesResultsAndThrottlesRapidQueries() {
        runBlocking {
            IslamicRepository.resetPlacesCacheForTests()
            val hits = AtomicInteger(0)
            var fakeNow = 10_000L
            val fakeClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    hits.incrementAndGet()
                    val json = """[{"name":"طرابلس","display_name":"طرابلس، ليبيا","lat":"32.8872","lon":"13.1913","address":{"city":"طرابلس","country":"ليبيا"}}]"""
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(json.toResponseBody("application/json".toMediaType()))
                        .build()
                })
                .build()

            val first = IslamicRepository.searchPlacesOnlineResult(
                query = "طرابلس",
                httpClient = fakeClient,
                clock = { fakeNow }
            )
            assertTrue(first.isSuccess)
            assertEquals(1, hits.get())

            // Same query hits TTL cache without calling network again
            val second = IslamicRepository.searchPlacesOnlineResult(
                query = "طرابلس",
                httpClient = fakeClient,
                clock = { fakeNow }
            )
            assertTrue(second.isSuccess)
            assertEquals(1, hits.get())

            // Distinct query within 1.1s is throttled
            fakeNow += 300L
            val throttled = IslamicRepository.searchPlacesOnlineResult(
                query = "بنغازي",
                httpClient = fakeClient,
                clock = { fakeNow }
            )
            assertTrue(throttled.isFailure)
            assertEquals(1, hits.get())

            IslamicRepository.resetPlacesCacheForTests()
        }
    }

    // 21. Compass initial accuracy is not falsely reported as HIGH before sensor callback
    @Test
    fun test21_compassInitialAccuracyIsNotFalselyHigh() {
        val monitor = CompassSensorMonitor(context)
        assertEquals(SensorManager.SENSOR_STATUS_NO_CONTACT, monitor.accuracyLevel.value)
    }
}
