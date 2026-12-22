package ly.zadalmuslim.app

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticsDatabase
import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticsMigrations
import ly.zadalmuslim.app.di.AppContainer
import ly.zadalmuslim.app.network.NetworkModule
import ly.zadalmuslim.app.viewmodel.MosquesViewModel
import ly.zadalmuslim.app.viewmodel.NusukViewModel
import ly.zadalmuslim.app.viewmodel.PrayerViewModel
import ly.zadalmuslim.app.viewmodel.QiblaViewModel
import ly.zadalmuslim.app.viewmodel.QuranViewModel
import ly.zadalmuslim.app.viewmodel.SettingsViewModel
import ly.zadalmuslim.app.viewmodel.TasbihViewModel
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppContainerTest {

    @Test
    fun `container reuses singletons and injects preferences into NusukViewModel`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val container = AppContainer(app)

        assertSame(NetworkModule.baseClient, container.okHttpClient)
        assertSame(container.preferences, container.preferences)
        assertSame(container.settingsRepository, container.settingsRepository)
        assertSame(container.preferences.diagnosticsRepository, container.diagnosticsRepository)

        val store = ViewModelStore()
        try {
            val vm = ViewModelProvider(store, container.nusukViewModelFactory(app))[NusukViewModel::class.java]
            val prayerVm = ViewModelProvider(store, container.prayerViewModelFactory())[PrayerViewModel::class.java]
            val quranVm = ViewModelProvider(store, container.quranViewModelFactory())[QuranViewModel::class.java]
            val settingsVm = ViewModelProvider(store, container.settingsViewModelFactory())[SettingsViewModel::class.java]
            val qiblaVm = ViewModelProvider(store, container.qiblaViewModelFactory())[QiblaViewModel::class.java]
            val mosquesVm = ViewModelProvider(store, container.mosquesViewModelFactory())[MosquesViewModel::class.java]
            val tasbihVm = ViewModelProvider(store, container.tasbihViewModelFactory())[TasbihViewModel::class.java]

            assertSame(container.preferences, vm.prefs)
            assertNotNull(prayerVm.uiState.value)
            assertNotNull(quranVm.uiState.value)
            assertNotNull(settingsVm.uiState.value)
            assertNotNull(qiblaVm.uiState.value)
            assertNotNull(mosquesVm.uiState.value)
            assertNotNull(tasbihVm.uiState.value)
            // Calling factory again on the same ViewModelStore must return the same lifecycle ViewModel instance
            assertSame(prayerVm, ViewModelProvider(store, container.prayerViewModelFactory())[PrayerViewModel::class.java])
            assertSame(qiblaVm, ViewModelProvider(store, container.qiblaViewModelFactory())[QiblaViewModel::class.java])
            assertSame(mosquesVm, ViewModelProvider(store, container.mosquesViewModelFactory())[MosquesViewModel::class.java])
        } finally {
            store.clear()
        }
    }

    @Test
    fun `diagnostics database exports v2 schema with expected tables and migration 1 to 2`() {
        assertTrue(
            "AdhanDiagnosticsMigrations.ALL must include MIGRATION_1_2 for version 2",
            AdhanDiagnosticsMigrations.ALL.contains(AdhanDiagnosticsMigrations.MIGRATION_1_2)
        )
        val schemaFile = java.io.File("schemas/${AdhanDiagnosticsDatabase::class.java.name}/2.json")
        assertTrue("Expected exported schema at ${schemaFile.path}", schemaFile.exists())
        val raw = schemaFile.readText(Charsets.UTF_8)
        val json = JSONObject(raw)
        val db = json.getJSONObject("database")
        assertEquals(2, db.getInt("version"))

        val entities = db.getJSONArray("entities")
        val tableNames = (0 until entities.length())
            .map { entities.getJSONObject(it).getString("tableName") }
            .toSet()

        assertTrue(tableNames.contains("adhan_logs"))
        assertTrue(tableNames.contains("diagnostic_kv"))
        assertTrue(tableNames.contains("diagnostic_test_state"))
    }
}
