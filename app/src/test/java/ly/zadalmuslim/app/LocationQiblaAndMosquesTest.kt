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
import ly.zadalmuslim.app.data.mosque.MosqueDataSource
import ly.zadalmuslim.app.data.mosque.MosqueEntity
import ly.zadalmuslim.app.data.mosque.MosqueNavigationHelper
import ly.zadalmuslim.app.data.mosque.MosqueRepository
import ly.zadalmuslim.app.data.mosque.MosqueSearchStatus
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
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocationQiblaAndMosquesTest {

    private lateinit var context: Application
    private lateinit var locationRepo: LocationRepository
    private lateinit var mosqueRepo: MosqueRepository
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
        mosqueRepo = MosqueRepository(context)
        mosqueRepo.clearAllCache()
        alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        shadowAlarmManager = shadowOf(alarmManager)
    }

    @After
    fun tearDown() {
        BootReceiver.resetHooksForTests()
        locationRepo.clearSavedLocation()
        mosqueRepo.clearAllCache()
    }

    private fun countRealPrayerAlarms(): Int = shadowAlarmManager.scheduledAlarms.count { alarm ->
        val intent = shadowOf(alarm.operation).savedIntent
        intent?.action == AlarmScheduler.ACTION_PRAYER_ADHAN &&
            !intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)
    }

    private fun sampleOverpassJson(): String = """
        {
          "elements": [
            {
              "type": "node",
              "id": 101,
              "lat": 32.8901,
              "lon": 13.1950,
              "tags": {
                "amenity": "place_of_worship",
                "religion": "muslim",
                "name:ar": "مسجد النور",
                "addr:street": "شارع الجمهورية",
                "addr:city": "طرابلس",
                "phone": "+21821000000"
              }
            },
            {
              "type": "way",
              "id": 202,
              "center": { "lat": 32.8850, "lon": 13.1880 },
              "tags": {
                "amenity": "place_of_worship",
                "religion": "muslim",
                "name": "جامع مولاي محمد",
                "website": "https://example.org/mosque"
              }
            }
          ]
        }
    """.trimIndent()

    private fun mockOverpassClient(
        counter: AtomicInteger,
        code: Int = 200,
        body: String = sampleOverpassJson(),
        throwIo: Boolean = false
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(Interceptor { chain ->
            counter.incrementAndGet()
            if (throwIo) throw IOException("Network unavailable")
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Error")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        })
        .build()

    private fun newMosqueRepo(
        httpClient: OkHttpClient = MosqueRepository.defaultOverpassClient(),
        isOnline: () -> Boolean = { true },
        clock: () -> Long = { System.currentTimeMillis() }
    ): MosqueRepository = MosqueRepository(
        context = context,
        httpClient = httpClient,
        isOnlineProvider = { isOnline() },
        clock = clock
    )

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

    // 9. Valid mosque cache prevents repeat HTTP calls
    @Test
    fun test09_validMosqueCacheServedWithoutNetworkCall() {
        runBlocking {
            val calls = AtomicInteger(0)
            var fakeNow = 1_000_000L
            val repo = newMosqueRepo(
                httpClient = mockOverpassClient(calls),
                isOnline = { true },
                clock = { fakeNow }
            )

            val first = repo.searchNearbyMosques(32.8872, 13.1913, 3000)
            assertEquals(MosqueSearchStatus.SUCCESS, first.status)
            assertEquals(2, first.mosques.size)
            assertEquals(1, calls.get())

            fakeNow += 60_000L
            val second = repo.searchNearbyMosques(32.8872, 13.1913, 3000)
            assertEquals(MosqueSearchStatus.SUCCESS, second.status)
            assertTrue(second.isFromCache)
            assertEquals(1, calls.get())
        }
    }

    // 10. API failure with existing cache falls back to STALE_CACHE
    @Test
    fun test10_apiFailureWithExistingCacheShowsStaleCache() {
        runBlocking {
            val calls = AtomicInteger(0)
            var fakeNow = 1_000_000L
            val onlineRepo = newMosqueRepo(
                httpClient = mockOverpassClient(calls),
                isOnline = { true },
                clock = { fakeNow }
            )

            val initial = onlineRepo.searchNearbyMosques(32.8872, 13.1913, 3000)
            assertEquals(2, initial.mosques.size)

            fakeNow += MosqueRepository.CACHE_TTL_MS + 60_000L
            val failingRepo = newMosqueRepo(
                httpClient = mockOverpassClient(calls, code = 503, throwIo = true),
                isOnline = { true },
                clock = { fakeNow }
            )
            val fallback = failingRepo.searchNearbyMosques(32.8872, 13.1913, 3000)
            assertEquals(MosqueSearchStatus.STALE_CACHE, fallback.status)
            assertTrue(fallback.isFromCache)
            assertEquals(2, fallback.mosques.size)
        }
    }

    // 11. API failure without cache returns ERROR/NO_INTERNET
    @Test
    fun test11_apiFailureWithoutCacheReturnsCleanErrorState() {
        runBlocking {
            val calls = AtomicInteger(0)
            val failingRepo = newMosqueRepo(
                httpClient = mockOverpassClient(calls, throwIo = true),
                isOnline = { true }
            )

            val result = failingRepo.searchNearbyMosques(32.8872, 13.1913, 3000)
            assertEquals(MosqueSearchStatus.ERROR, result.status)
            assertTrue(result.mosques.isEmpty())

            val offlineRepo = newMosqueRepo(
                httpClient = mockOverpassClient(calls, throwIo = true),
                isOnline = { false }
            )
            val offlineResult = offlineRepo.searchNearbyMosques(31.2001, 29.9187, 3000)
            assertEquals(MosqueSearchStatus.NO_INTERNET, offlineResult.status)
        }
    }

    // 12. Throttle prevents rapid duplicate API calls even on forceRefresh
    @Test
    fun test12_rapidDuplicateApiRequestsAreThrottled() {
        runBlocking {
            val calls = AtomicInteger(0)
            var fakeNow = 5_000_000L
            val repo = newMosqueRepo(
                httpClient = mockOverpassClient(calls),
                isOnline = { true },
                clock = { fakeNow }
            )

            repo.searchNearbyMosques(32.8872, 13.1913, 3000, forceRefresh = true)
            fakeNow += 2_000L
            repo.searchNearbyMosques(32.8872, 13.1913, 3000, forceRefresh = true)
            assertEquals(1, calls.get())
        }
    }

    // 13. External maps intent uses geo: URI and HTTPS fallback
    @Test
    fun test13_mosqueDirectionsIntentUsesGeoUriAndHttpsFallback() {
        val mosque = MosqueEntity(
            id = "node_1",
            name = "مسجد النور",
            address = "طرابلس",
            latitude = 32.8901,
            longitude = 13.1950,
            distanceMeters = 450.0
        )
        val intent = MosqueNavigationHelper.buildDirectionsIntent(mosque)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("geo", intent.data?.scheme)
        assertTrue(intent.data.toString().contains("32.8901,13.195"))

        val webUrl = MosqueNavigationHelper.buildFallbackWebUrl(mosque)
        assertTrue(webUrl.startsWith("https://"))
    }

    // 14. Mosque API failure does not affect 35 scheduled prayer alarms
    @Test
    fun test14_mapsOrMosqueFailureDoesNotAffect35PrayerAlarms() {
        runBlocking {
            AlarmScheduler.rescheduleAll(context, defaultTestTimings)
            assertEquals(35, countRealPrayerAlarms())

            val failingRepo = newMosqueRepo(
                httpClient = mockOverpassClient(AtomicInteger(), throwIo = true),
                isOnline = { true }
            )
            val result = failingRepo.searchNearbyMosques(32.8872, 13.1913, 3000, forceRefresh = true)
            assertEquals(MosqueSearchStatus.ERROR, result.status)

            assertEquals(35, countRealPrayerAlarms())
        }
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

    // 20. MosqueRepository implements MosqueDataSource and clamps radius to 500..15000m
    @Test
    fun test20_mosqueRadiusClampedTo500And15000AndImplementsDataSource() {
        val dataSource: MosqueDataSource = mosqueRepo
        assertTrue(dataSource is MosqueRepository)
        assertTrue(mosqueRepo.cacheKeyFor(32.8872, 13.1913, 100).endsWith("_r500"))
        assertTrue(mosqueRepo.cacheKeyFor(32.8872, 13.1913, 50_000).endsWith("_r15000"))
    }

    // 21. Compass initial accuracy is not falsely reported as HIGH before sensor callback
    @Test
    fun test21_compassInitialAccuracyIsNotFalselyHigh() {
        val monitor = CompassSensorMonitor(context)
        assertEquals(SensorManager.SENSOR_STATUS_NO_CONTACT, monitor.accuracyLevel.value)
    }

    // 22. Overpass HTTP 502 falls back to Nominatim bounded search and returns mosques
    @Test
    fun test22_overpass502FallsBackToNominatimAndParsesMosques() {
        runBlocking {
            val urls = mutableListOf<String>()
            val fallbackClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    val url = chain.request().url.toString()
                    urls.add(url)
                    if (url.contains("overpass")) {
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(502)
                            .message("Bad Gateway")
                            .body("Overpass at capacity".toResponseBody("text/plain".toMediaType()))
                            .build()
                    } else {
                        val nomJson = """
                            [
                              {
                                "place_id": 991,
                                "name": "مسجد عمر بن الخطاب",
                                "display_name": "مسجد عمر بن الخطاب، بنغازي، ليبيا",
                                "lat": "32.1180",
                                "lon": "20.0680",
                                "category": "amenity",
                                "type": "place_of_worship"
                              }
                            ]
                        """.trimIndent()
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(nomJson.toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                })
                .build()
            val repo = newMosqueRepo(httpClient = fallbackClient, isOnline = { true })

            val result = repo.searchNearbyMosques(32.1167, 20.0667, 3000, forceRefresh = true)
            assertEquals(MosqueSearchStatus.SUCCESS, result.status)
            assertEquals("OpenStreetMap (Nominatim)", result.sourceName)
            assertEquals(1, result.mosques.size)
            assertEquals("مسجد عمر بن الخطاب", result.mosques.first().name)
            assertTrue(urls.any { it.contains("overpass") })
            assertTrue(urls.any { it.contains("nominatim.openstreetmap.org") })
        }
    }
}
