package ly.zadalmuslim.app

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import ly.zadalmuslim.app.data.SettingsRepository
import ly.zadalmuslim.app.di.AppContainer
import ly.zadalmuslim.app.model.AdhkarCategory
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.util.QiblaMath
import ly.zadalmuslim.app.viewmodel.MosquesViewModel
import ly.zadalmuslim.app.viewmodel.PrayerViewModel
import ly.zadalmuslim.app.viewmodel.QiblaViewModel
import ly.zadalmuslim.app.viewmodel.QuranViewModel
import ly.zadalmuslim.app.viewmodel.SettingsViewModel
import ly.zadalmuslim.app.viewmodel.TasbihViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FeatureViewModelsTest {

    private lateinit var app: Application
    private lateinit var container: AppContainer
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var store: ViewModelStore

    private lateinit var prayerVm: PrayerViewModel
    private lateinit var quranVm: QuranViewModel
    private lateinit var settingsVm: SettingsViewModel
    private lateinit var qiblaVm: QiblaViewModel
    private lateinit var mosquesVm: MosquesViewModel
    private lateinit var tasbihVm: TasbihViewModel

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        app = ApplicationProvider.getApplicationContext()
        container = AppContainer(app)
        settingsRepo = container.settingsRepository
        val tripoli = NusukCatalog.cities.first { it.id == "tripoli" }
        settingsRepo.update {
            it.copy(
                cityId = tripoli.id,
                cityNameAr = tripoli.nameAr,
                latitude = tripoli.latitude,
                longitude = tripoli.longitude,
                methodId = tripoli.methodId,
                timeZoneId = tripoli.timeZoneId,
                use24HourFormat = false,
                tasbihCount = 0,
                tasbihTotalCount = 0L,
                tasbihTargetCount = 33
            )
        }
        store = ViewModelStore()
        prayerVm = ViewModelProvider(store, container.prayerViewModelFactory())[PrayerViewModel::class.java]
        quranVm = ViewModelProvider(store, container.quranViewModelFactory())[QuranViewModel::class.java]
        settingsVm = ViewModelProvider(store, container.settingsViewModelFactory())[SettingsViewModel::class.java]
        qiblaVm = ViewModelProvider(store, container.qiblaViewModelFactory())[QiblaViewModel::class.java]
        mosquesVm = ViewModelProvider(store, container.mosquesViewModelFactory())[MosquesViewModel::class.java]
        tasbihVm = ViewModelProvider(store, container.tasbihViewModelFactory())[TasbihViewModel::class.java]
        drainCoroutines()
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun drainCoroutines() {
        repeat(5) {
            testDispatcher.scheduler.runCurrent()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `all six feature view models are real lifecycle ViewModels with valid initial state`() {
        listOf<Any>(prayerVm, quranVm, settingsVm, qiblaVm, mosquesVm, tasbihVm).forEach { vm ->
            assertTrue(
                "${vm::class.simpleName} must extend androidx.lifecycle.ViewModel",
                ViewModel::class.java.isAssignableFrom(vm::class.java)
            )
        }

        // PrayerViewModel initial state
        assertTrue(prayerVm.uiState.value.prayerItems.isNotEmpty())
        assertTrue(prayerVm.uiState.value.nextPrayerNameAr.isNotBlank())

        // QuranViewModel initial state
        assertEquals(114, quranVm.uiState.value.surahList.size)
        assertEquals(1, quranVm.uiState.value.activeReaderSurahNumber)

        // SettingsViewModel initial state
        assertTrue(settingsVm.uiState.value.muezzinCatalog.isNotEmpty())
        assertFalse(settingsVm.uiState.value.showPermissionsOnboardingDialog)

        // QiblaViewModel initial state matches Tripoli bearing
        val expectedTripoliBearing = QiblaMath.calculateQiblaBearing(32.8872, 13.1913)
        assertTrue(abs(qiblaVm.uiState.value.qiblaBearingDeg - expectedTripoliBearing) < 0.5)
        assertTrue(qiblaVm.uiState.value.distanceToKaabaKm > 2500.0)

        // MosquesViewModel initial state
        assertEquals("", mosquesVm.uiState.value.locationSearchQuery)

        // TasbihViewModel initial state
        assertEquals(AdhkarCategory.MORNING, tasbihVm.uiState.value.selectedAdhkarCategory)
        assertTrue(tasbihVm.uiState.value.adhkarRemainingMap.isNotEmpty())
    }

    @Test
    fun `settingsRepository update propagates reactively to observing ViewModels`() {
        val riyadh = NusukCatalog.cities.first { it.id == "riyadh" }
        val beforePrayerFormatted = prayerVm.uiState.value.prayerItems.map { it.displayTime }
        val beforeBearing = qiblaVm.uiState.value.qiblaBearingDeg

        settingsRepo.update {
            it.copy(
                cityId = riyadh.id,
                cityNameAr = riyadh.nameAr,
                latitude = riyadh.latitude,
                longitude = riyadh.longitude,
                methodId = riyadh.methodId,
                timeZoneId = riyadh.timeZoneId,
                use24HourFormat = true
            )
        }
        drainCoroutines()

        assertEquals("riyadh", settingsRepo.settings.value.cityId)
        assertTrue(settingsRepo.settings.value.use24HourFormat)

        val expectedRiyadhBearing = QiblaMath.calculateQiblaBearing(riyadh.latitude, riyadh.longitude)
        assertNotEquals(beforeBearing, qiblaVm.uiState.value.qiblaBearingDeg, 1.0)
        assertTrue(abs(qiblaVm.uiState.value.qiblaBearingDeg - expectedRiyadhBearing) < 0.5)

        val afterPrayerFormatted = prayerVm.uiState.value.prayerItems.map { it.displayTime }
        assertNotEquals("PrayerViewModel should recompute timings when SettingsRepository updates", beforePrayerFormatted, afterPrayerFormatted)
    }

    @Test
    fun `mosquesViewModel selectCity propagates through settingsRepository to prayer and qibla without callbacks`() {
        val tripoliBearing = qiblaVm.uiState.value.qiblaBearingDeg
        val tripoliDistance = qiblaVm.uiState.value.distanceToKaabaKm
        val tripoliTimes = prayerVm.uiState.value.prayerItems.map { it.key to it.displayTime }

        val london = NusukCatalog.cities.first { it.id == "london" }
        mosquesVm.selectCity(london)
        drainCoroutines()

        // SettingsRepository reflects London
        assertEquals("london", settingsRepo.current.cityId)
        assertEquals(london.latitude, settingsRepo.current.latitude, 0.0001)
        assertEquals(london.longitude, settingsRepo.current.longitude, 0.0001)
        assertEquals(london.timeZoneId, settingsRepo.current.timeZoneId)

        // QiblaViewModel reactively recomputed bearing & distance for London
        val expectedLondonBearing = QiblaMath.calculateQiblaBearing(london.latitude, london.longitude)
        val expectedLondonDistance = QiblaMath.calculateDistanceKm(london.latitude, london.longitude)
        assertTrue(abs(qiblaVm.uiState.value.qiblaBearingDeg - expectedLondonBearing) < 0.5)
        assertTrue(abs(qiblaVm.uiState.value.distanceToKaabaKm - expectedLondonDistance) < 5.0)
        assertNotEquals(tripoliBearing, qiblaVm.uiState.value.qiblaBearingDeg, 5.0)
        assertNotEquals(tripoliDistance, qiblaVm.uiState.value.distanceToKaabaKm, 100.0)

        // PrayerViewModel reactively recomputed prayer schedule for London
        var londonTimes = prayerVm.uiState.value.prayerItems.map { it.key to it.displayTime }
        repeat(20) {
            if (londonTimes != tripoliTimes && londonTimes.size == 6) return@repeat
            Thread.sleep(25)
            drainCoroutines()
            londonTimes = prayerVm.uiState.value.prayerItems.map { it.key to it.displayTime }
        }
        assertEquals(6, londonTimes.size)
        assertNotEquals(
            "Expected London times to differ from Tripoli times; city=${settingsRepo.current.cityId}, tz=${settingsRepo.current.timeZoneId}, err=${prayerVm.uiState.value.prayerError}, updatedAt=${prayerVm.uiState.value.lastTimingsUpdatedMillis}",
            tripoliTimes,
            londonTimes
        )
    }

    @Test
    fun `feature-local actions mutate only their owning ViewModel and shared settings cleanly`() {
        tasbihVm.incrementTasbih()
        drainCoroutines()
        assertEquals(1, settingsRepo.current.tasbihCount)
        assertEquals(1L, settingsRepo.current.tasbihTotalCount)

        quranVm.updateSurahSearch("الكهف")
        drainCoroutines()
        assertEquals("الكهف", quranVm.uiState.value.surahSearchQuery)

        settingsVm.openPermissionsDialog()
        settingsVm.set24HourFormat(true)
        drainCoroutines()
        assertTrue(settingsVm.uiState.value.showPermissionsOnboardingDialog)
        assertTrue(settingsRepo.current.use24HourFormat)

        mosquesVm.updateLocationSearchQuery("طرابلس")
        drainCoroutines()
        assertEquals("طرابلس", mosquesVm.uiState.value.locationSearchQuery)
    }
}
