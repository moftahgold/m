package ly.zadalmuslim.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single reactive source of truth for user settings, location, and timezone.
 * Backed by [NusukPreferences] so multiple real [androidx.lifecycle.ViewModel]s can
 * observe changes via [settings] without holding callbacks or references to each other.
 */
class SettingsRepository(
    val preferences: NusukPreferences
) {
    private val _settings = MutableStateFlow(preferences.load())
    val settings: StateFlow<NusukSettingsSnapshot> = _settings.asStateFlow()

    val current: NusukSettingsSnapshot
        get() = _settings.value

    fun refreshFromDisk(): NusukSettingsSnapshot {
        val loaded = preferences.load()
        _settings.value = loaded
        return loaded
    }

    fun update(transform: (NusukSettingsSnapshot) -> NusukSettingsSnapshot): NusukSettingsSnapshot {
        val updated = preferences.update(transform)
        _settings.value = updated
        return updated
    }
}
