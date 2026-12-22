package ly.zadalmuslim.app.di

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.data.SettingsRepository
import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticsRepository
import ly.zadalmuslim.app.network.NetworkModule
import ly.zadalmuslim.app.viewmodel.MosquesViewModel
import ly.zadalmuslim.app.viewmodel.NusukViewModel
import ly.zadalmuslim.app.viewmodel.PrayerViewModel
import ly.zadalmuslim.app.viewmodel.QiblaViewModel
import ly.zadalmuslim.app.viewmodel.QuranViewModel
import ly.zadalmuslim.app.viewmodel.SettingsViewModel
import ly.zadalmuslim.app.viewmodel.TasbihViewModel
import okhttp3.OkHttpClient

/**
 * Lightweight manual dependency injection container owned by [ly.zadalmuslim.app.ZadApplication].
 * Centralizes shared singletons and creates real [ViewModel] instances via [ViewModelProvider.Factory]
 * without heavy reflection/code-gen DI frameworks.
 */
open class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext

    open val clockMillis: () -> Long = { System.currentTimeMillis() }

    open val okHttpClient: OkHttpClient by lazy {
        NetworkModule.baseClient
    }

    open val preferences: NusukPreferences by lazy {
        NusukPreferences(appContext)
    }

    open val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(preferences)
    }

    open val diagnosticsRepository: AdhanDiagnosticsRepository
        get() = preferences.diagnosticsRepository

    fun nusukViewModelFactory(
        application: Application,
        createDelegates: Boolean = false
    ): ViewModelProvider.Factory = singleFactory(NusukViewModel::class.java) {
        NusukViewModel(
            application = application,
            prefs = preferences,
            settingsRepository = settingsRepository,
            createDelegates = createDelegates
        )
    }

    fun prayerViewModelFactory(): ViewModelProvider.Factory =
        singleFactory(PrayerViewModel::class.java) {
            PrayerViewModel(appContext, settingsRepository)
        }

    fun quranViewModelFactory(): ViewModelProvider.Factory =
        singleFactory(QuranViewModel::class.java) {
            QuranViewModel(appContext, settingsRepository)
        }

    fun settingsViewModelFactory(): ViewModelProvider.Factory =
        singleFactory(SettingsViewModel::class.java) {
            SettingsViewModel(appContext, settingsRepository)
        }

    fun qiblaViewModelFactory(): ViewModelProvider.Factory =
        singleFactory(QiblaViewModel::class.java) {
            QiblaViewModel(appContext, settingsRepository)
        }

    fun mosquesViewModelFactory(): ViewModelProvider.Factory =
        singleFactory(MosquesViewModel::class.java) {
            MosquesViewModel(appContext, settingsRepository)
        }

    fun tasbihViewModelFactory(): ViewModelProvider.Factory =
        singleFactory(TasbihViewModel::class.java) {
            TasbihViewModel(appContext, settingsRepository)
        }

    private fun <VM : ViewModel> singleFactory(
        expectedClass: Class<VM>,
        creator: () -> VM
    ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(expectedClass)) {
                "Unsupported ViewModel class: ${modelClass.name} (expected ${expectedClass.name})"
            }
            return creator() as T
        }
    }
}
