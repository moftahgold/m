package ly.zadalmuslim.app

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.data.SettingsRepository
import ly.zadalmuslim.app.viewmodel.LocationFailure
import ly.zadalmuslim.app.viewmodel.LocationSettingsChecker
import ly.zadalmuslim.app.viewmodel.MosquesViewModel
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
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GpsLocationResolutionTest {

    private lateinit var context: Context
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var store: ViewModelStore
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        val prefs = NusukPreferences(context)
        settingsRepo = SettingsRepository(prefs)
        store = ViewModelStore()
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        checker: LocationSettingsChecker,
        hasPermission: () -> Boolean,
        timeoutMs: Long = 50L
    ): MosquesViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MosquesViewModel(
                    appContext = context,
                    settingsRepository = settingsRepo,
                    locationSettingsChecker = checker,
                    hasLocationPermission = hasPermission,
                    gpsTimeoutMs = timeoutMs
                ) as T
            }
        }
        return ViewModelProvider(store, factory)[MosquesViewModel::class.java]
    }

    private fun drain() {
        repeat(4) {
            testDispatcher.scheduler.runCurrent()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun waitForGpsCoords(expectedLat: Double) {
        repeat(25) {
            drain()
            if (settingsRepo.current.isGpsActive && kotlin.math.abs(settingsRepo.current.latitude - expectedLat) < 0.001) {
                return
            }
            shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
            Thread.sleep(20)
        }
    }

    @Test
    fun `missing permission emits PERMISSION_DENIED and distinguishes permanent denial`() {
        val checker = FakeChecker(serviceEnabled = true, gmsAvailable = false)
        val vm = createViewModel(checker, hasPermission = { false })

        vm.requestGpsLocation()
        assertEquals(LocationFailure.PERMISSION_DENIED, vm.uiState.value.locationFailure)
        assertEquals(1, vm.uiState.value.permissionRequestTrigger)
        assertFalse(vm.uiState.value.permissionPermanentlyDenied)

        vm.onLocationPermissionResult(granted = false, shouldShowRationale = false)
        assertEquals(LocationFailure.PERMISSION_PERMANENTLY_DENIED, vm.uiState.value.locationFailure)
        assertTrue(vm.uiState.value.permissionPermanentlyDenied)
        assertTrue(
            vm.uiState.value.gpsStatusMessage?.contains("إعدادات التطبيق") == true
        )
    }

    @Test
    fun `gms resolvable exception emits resolution request and approval resumes gps fetch`() {
        val dummyPending = PendingIntent.getActivity(
            context,
            100,
            Intent("ly.zadalmuslim.TEST_RESOLUTION"),
            PendingIntent.FLAG_IMMUTABLE
        )
        val checker = FakeChecker(
            serviceEnabled = false,
            gmsAvailable = true,
            resolvableSender = dummyPending.intentSender
        )
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        shadowOf(lm).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)

        val vm = createViewModel(checker, hasPermission = { true })
        vm.requestGpsLocation()

        assertEquals(LocationFailure.SERVICE_OFF, vm.uiState.value.locationFailure)
        assertNotNull(vm.uiState.value.locationResolutionRequest)
        assertFalse(vm.uiState.value.showLocationServiceDialog)

        // Simulate user approving system "Turn on location" dialog
        checker.serviceEnabled = true
        checker.gmsAvailable = false // Use Android LM path directly in Robolectric
        val fix = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 32.8872
            longitude = 13.1913
        }
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, fix)

        vm.onLocationSettingsResolutionResult(approved = true)
        waitForGpsCoords(32.8872)

        assertNull(vm.uiState.value.locationResolutionRequest)
        assertNull(vm.uiState.value.locationFailure)
        assertTrue(settingsRepo.current.isGpsActive)
        assertEquals(32.8872, settingsRepo.current.latitude, 0.001)
    }

    @Test
    fun `without gms service off opens dialog and auto retries on resume when enabled`() {
        val checker = FakeChecker(serviceEnabled = false, gmsAvailable = false)
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        shadowOf(lm).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)

        val vm = createViewModel(checker, hasPermission = { true })
        vm.requestGpsLocation()

        assertEquals(LocationFailure.SERVICE_OFF, vm.uiState.value.locationFailure)
        assertTrue(vm.uiState.value.showLocationServiceDialog)
        assertTrue(vm.uiState.value.pendingRetryOnResume)

        vm.markOpenedLocationSettings()
        assertFalse(vm.uiState.value.showLocationServiceDialog)
        assertTrue(vm.uiState.value.pendingRetryOnResume)

        // Return to app while still off -> does not retry
        vm.onAppResumed()
        assertTrue(vm.uiState.value.pendingRetryOnResume)

        // User enables location service and returns to app -> auto-retries and gets fix
        checker.serviceEnabled = true
        val fix = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 21.4225
            longitude = 39.8262
        }
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, fix)

        vm.onAppResumed()
        waitForGpsCoords(21.4225)

        assertFalse(vm.uiState.value.pendingRetryOnResume)
        assertNull(vm.uiState.value.locationFailure)
        assertEquals(21.4225, settingsRepo.current.latitude, 0.001)
    }

    @Test
    fun `enabled service with no provider and no cached location reports NO_FIX`() {
        val checker = FakeChecker(serviceEnabled = true, gmsAvailable = false)
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        shadowOf(lm).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, null)
        shadowOf(lm).setLastKnownLocation(LocationManager.NETWORK_PROVIDER, null)
        shadowOf(lm).setLastKnownLocation(LocationManager.PASSIVE_PROVIDER, null)

        val vm = createViewModel(checker, hasPermission = { true })
        vm.clearSavedLocation()
        vm.requestGpsLocation()
        drain()

        assertFalse(vm.uiState.value.isFetchingGps)
        assertEquals(LocationFailure.NO_FIX, vm.uiState.value.locationFailure)
    }

    @Test
    fun `enabled provider that never delivers fix times out with TIMEOUT state`() {
        val checker = FakeChecker(serviceEnabled = true, gmsAvailable = false)
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        shadowOf(lm).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, null)
        shadowOf(lm).setLastKnownLocation(LocationManager.NETWORK_PROVIDER, null)
        shadowOf(lm).setLastKnownLocation(LocationManager.PASSIVE_PROVIDER, null)

        val vm = createViewModel(checker, hasPermission = { true }, timeoutMs = 40L)
        vm.clearSavedLocation()
        vm.requestGpsLocation()
        testDispatcher.scheduler.advanceTimeBy(100L)
        drain()

        assertFalse(vm.uiState.value.isFetchingGps)
        assertEquals(LocationFailure.TIMEOUT, vm.uiState.value.locationFailure)
    }

    @Test
    fun `requestOpenNearbyMosquesOnMap runs gps flow when no valid location and emits openMapsRequestTrigger on fix`() {
        val checker = FakeChecker(serviceEnabled = true, gmsAvailable = false)
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        shadowOf(lm).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)
        val fix = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 32.1167
            longitude = 20.0667
        }
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, fix)

        settingsRepo.update { it.copy(isGpsActive = false) }
        val vm = createViewModel(checker, hasPermission = { true })
        vm.clearSavedLocation()
        vm.requestOpenNearbyMosquesOnMap()
        waitForGpsCoords(32.1167)

        assertTrue(vm.uiState.value.openMapsRequestTrigger > 0)
        assertEquals(32.1167, settingsRepo.current.latitude, 0.001)
    }

    private class FakeChecker(
        var serviceEnabled: Boolean,
        var gmsAvailable: Boolean,
        private val resolvableSender: IntentSender? = null
    ) : LocationSettingsChecker {
        override fun isLocationServiceEnabled(): Boolean = serviceEnabled
        override fun isGmsAvailable(): Boolean = gmsAvailable
        override fun checkGmsLocationSettings(
            onSatisfied: () -> Unit,
            onResolvable: (IntentSender) -> Unit,
            onUnavailable: () -> Unit
        ) {
            when {
                serviceEnabled -> onSatisfied()
                resolvableSender != null -> onResolvable(resolvableSender)
                else -> onUnavailable()
            }
        }
    }
}
