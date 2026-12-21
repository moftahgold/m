package ly.zadalmuslim.app

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticsDatabase
import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticsMigrations
import ly.zadalmuslim.app.di.AppContainer
import ly.zadalmuslim.app.network.NetworkModule
import ly.zadalmuslim.app.viewmodel.NusukViewModel
import org.json.JSONObject
import org.junit.Assert.assertEquals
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
        assertSame(container.preferences.diagnosticsRepository, container.diagnosticsRepository)

        val store = ViewModelStore()
        try {
            val vm = ViewModelProvider(store, container.nusukViewModelFactory(app))[NusukViewModel::class.java]
            assertSame(container.preferences, vm.prefs)
        } finally {
            store.clear()
        }
    }

    @Test
    fun `diagnostics database exports v1 schema with expected tables and empty migrations`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertTrue(
            "AdhanDiagnosticsMigrations.ALL must remain empty while DB version is 1",
            AdhanDiagnosticsMigrations.ALL.isEmpty()
        )
        val schemaFile = java.io.File("schemas/${AdhanDiagnosticsDatabase::class.java.name}/1.json")
        assertTrue("Expected exported schema at ${schemaFile.path}", schemaFile.exists())
        val raw = schemaFile.readText(Charsets.UTF_8)
        val json = JSONObject(raw)
        val db = json.getJSONObject("database")
        assertEquals(1, db.getInt("version"))

        val entities = db.getJSONArray("entities")
        val tableNames = (0 until entities.length())
            .map { entities.getJSONObject(it).getString("tableName") }
            .toSet()

        assertTrue(tableNames.contains("adhan_logs"))
        assertTrue(tableNames.contains("diagnostic_kv"))
        assertTrue(tableNames.contains("diagnostic_test_state"))
    }
}
