package ly.zadalmuslim.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.AdhkarCatalog
import ly.zadalmuslim.app.data.NusukPreferences
import ly.zadalmuslim.app.data.NusukSettingsSnapshot
import ly.zadalmuslim.app.model.AdhkarCategory
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.util.TasbihHaptics

/**
 * Feature ViewModel owning Adhkar category/counters and Tasbih counter & haptics state.
 */
class TasbihViewModel(
    private val appContext: Context,
    private val prefs: NusukPreferences,
    private val uiState: MutableStateFlow<NusukUiState>,
    private val updateSettings: ((NusukSettingsSnapshot) -> NusukSettingsSnapshot) -> Unit
) : ViewModel() {

    fun initialAdhkarRemainingMap(): Map<String, Int> = buildMap {
        AdhkarCatalog.allTrackedItems().forEach { put(it.id, it.repeatCount) }
    }

    fun selectAdhkarCategory(category: AdhkarCategory) {
        uiState.update { it.copy(selectedAdhkarCategory = category) }
    }

    fun decrementDhikr(id: String) {
        uiState.update { state ->
            val current = state.adhkarRemainingMap[id] ?: 0
            if (current <= 0) return@update state
            val mutable = state.adhkarRemainingMap.toMutableMap()
            mutable[id] = current - 1
            state.copy(adhkarRemainingMap = mutable)
        }
    }

    fun resetAdhkarCategory(category: AdhkarCategory) {
        val source = AdhkarCatalog.itemsForCategory(category)
        uiState.update { state ->
            val mutable = state.adhkarRemainingMap.toMutableMap()
            source.forEach { mutable[it.id] = it.repeatCount }
            state.copy(adhkarRemainingMap = mutable)
        }
    }

    fun incrementTasbih() {
        var hitTarget = false
        val updated = prefs.update { snapshot ->
            val target = snapshot.tasbihTargetCount
            val nextCount = if (target > 0 && snapshot.tasbihCount >= target) {
                1
            } else {
                snapshot.tasbihCount + 1
            }
            val nextCycles = if (target > 0 && nextCount == target) {
                hitTarget = true
                snapshot.tasbihCyclesCount + 1
            } else {
                snapshot.tasbihCyclesCount
            }
            snapshot.copy(
                tasbihCount = nextCount,
                tasbihTotalCount = snapshot.tasbihTotalCount + 1L,
                tasbihCyclesCount = nextCycles
            )
        }
        if (hitTarget) {
            when {
                updated.tasbihVibrateOnTarget -> TasbihHaptics.vibrateTargetReached(appContext)
                updated.tasbihVibrateOnTap -> TasbihHaptics.vibrateTap(appContext)
            }
            uiState.update {
                it.copy(
                    settings = updated,
                    tasbihTargetReachedPulse = it.tasbihTargetReachedPulse + 1
                )
            }
        } else {
            if (updated.tasbihVibrateOnTap) {
                TasbihHaptics.vibrateTap(appContext)
            }
            uiState.update { it.copy(settings = updated) }
        }
    }

    fun decrementTasbih() {
        updateSettings { snapshot ->
            if (snapshot.tasbihCount <= 0) return@updateSettings snapshot
            snapshot.copy(
                tasbihCount = (snapshot.tasbihCount - 1).coerceAtLeast(0),
                tasbihTotalCount = (snapshot.tasbihTotalCount - 1L).coerceAtLeast(0L)
            )
        }
    }

    fun resetTasbih() {
        updateSettings { it.copy(tasbihCount = 0, tasbihCyclesCount = 0) }
    }

    fun resetTasbihTotal() {
        updateSettings { it.copy(tasbihCount = 0, tasbihCyclesCount = 0, tasbihTotalCount = 0L) }
        uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.msg_tasbih_total_reset)) }
    }

    fun setTasbihTarget(target: Int) {
        val safeTarget = target.coerceIn(0, 100000)
        updateSettings { snapshot ->
            val wrappedCount = if (safeTarget > 0 && snapshot.tasbihCount > safeTarget) {
                snapshot.tasbihCount % safeTarget
            } else {
                snapshot.tasbihCount
            }
            snapshot.copy(tasbihTargetCount = safeTarget, tasbihCount = wrappedCount)
        }
    }

    fun setTasbihVibrateOnTap(enabled: Boolean) {
        updateSettings { it.copy(tasbihVibrateOnTap = enabled) }
        if (enabled) TasbihHaptics.vibrateTap(appContext)
    }

    fun setTasbihVibrateOnTarget(enabled: Boolean) {
        updateSettings { it.copy(tasbihVibrateOnTarget = enabled) }
        if (enabled) TasbihHaptics.vibrateTap(appContext)
    }

    fun selectTasbihPhrase(phrase: String) {
        updateSettings {
            it.copy(
                tasbihPhrase = phrase.trim().ifBlank { NusukCatalog.tasbihPhrases.first() },
                tasbihCount = 0
            )
        }
    }
}
