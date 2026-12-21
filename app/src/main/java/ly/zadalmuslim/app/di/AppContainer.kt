package ly.zadalmuslim.app.di

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.data.diagnostics.AdhanDiagnosticsRepository
import ly.zadalmuslim.app.network.NetworkModule
import ly.zadalmuslim.app.viewmodel.NusukViewModel
import okhttp3.OkHttpClient

/**
 * Lightweight manual dependency injection container owned by [ly.zadalmuslim.app.ZadApplication].
 * Avoids heavy reflection/code-gen DI overhead while centralizing shared singletons and
 * enabling clean constructor injection for ViewModels and tests.
 */
open class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext

    open val okHttpClient: OkHttpClient by lazy {
        NetworkModule.baseClient
    }

    open val preferences: NusukPreferences by lazy {
        NusukPreferences(appContext)
    }

    open val diagnosticsRepository: AdhanDiagnosticsRepository
        get() = preferences.diagnosticsRepository

    fun nusukViewModelFactory(application: Application): ViewModelProvider.Factory =
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(NusukViewModel::class.java)) {
                    "Unsupported ViewModel class: ${modelClass.name}"
                }
                return NusukViewModel(application, preferences) as T
            }
        }
}
