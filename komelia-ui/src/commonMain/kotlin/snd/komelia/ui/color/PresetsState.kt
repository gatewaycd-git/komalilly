// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.color

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.preset_gone
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.preset_name_taken
import org.jetbrains.compose.resources.getString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.color.ColorCurvePoints
import snd.komelia.color.ColorCurvePreset
import snd.komelia.color.ColorLevelChannels
import snd.komelia.color.ColorLevelsPreset
import snd.komelia.color.Preset
import snd.komelia.color.repository.ColorCurvePresetRepository
import snd.komelia.color.repository.ColorLevelsPresetRepository

sealed class PresetsState<T : Preset>(
    protected val appNotifications: AppNotifications,
    protected val coroutineScope: CoroutineScope,
) {
    val selectedPreset = MutableStateFlow<T?>(null)
    val presets = MutableStateFlow<List<T>>(emptyList())

    suspend fun initialize() {
        presets.value = getPresets()
    }

    private fun tellGone() {
        coroutineScope.launch { appNotifications.add(AppNotification.Error(getString(Res.string.preset_gone))) }
    }

    fun onPresetSelect(preset: T) {
        val selectedPreset = presets.value.firstOrNull { it.name == preset.name }
        if (selectedPreset == null) {
            tellGone()
            return
        }
        this.selectedPreset.value = selectedPreset
        presetSelect(selectedPreset)
    }

    fun onPresetDelete(preset: T) {
        val deletePreset = presets.value.firstOrNull { it.name == preset.name }
        if (deletePreset == null) {
            tellGone()
            return
        }
        // fork (24 Dec): deleted first, then taken off the list: the other way round it was looked up in the list to be
        // deleted, never found there, and back the next time
        coroutineScope.launch {
            appNotifications.runCatchingToNotifications {
                presetDelete(deletePreset)
                presets.update { it.minus(deletePreset) }
                selectedPreset.value = null
            }
        }
    }


    fun onPresetAdd(presetName: String, override: Boolean = false) {
        val existingPreset = presets.value.firstOrNull { it.name == presetName }
        if (existingPreset != null && !override) {
            coroutineScope.launch {
                appNotifications.add(AppNotification.Error(getString(Res.string.preset_name_taken)))
            }
            return
        }

        coroutineScope.launch {
            appNotifications.runCatchingToNotifications {
                val preset = presetSave(presetName)
                presets.update { presets ->
                    val index = presets.indexOfFirst { it.name == preset.name }
                    if (index == -1) presets + preset
                    else presets.toMutableList().also { it[index] = preset }
                }
                onPresetSelect(preset)
            }
        }
    }

    fun deselectCurrent() {
        selectedPreset.value = null
    }

    protected abstract suspend fun getPresets(): List<T>
    protected abstract suspend fun presetSave(name: String): T
    protected abstract suspend fun presetUpdate(name: String): T

    protected abstract suspend fun presetDelete(preset: T)
    protected abstract fun presetSelect(preset: T)
}

class CurvePresetsState(
    private val presetRepository: ColorCurvePresetRepository,
    private val points: StateFlow<ColorCurvePoints>,
    private val onPointsChange: (ColorCurvePoints) -> Unit,
    appNotifications: AppNotifications,
    coroutineScope: CoroutineScope,
) : PresetsState<ColorCurvePreset>(
    appNotifications,
    coroutineScope
) {
    override suspend fun getPresets(): List<ColorCurvePreset> {
        return presetRepository.getPresets()
    }

    override suspend fun presetSave(name: String): ColorCurvePreset {
        val preset = ColorCurvePreset(name, points.value)
        presetRepository.savePreset(preset)
        return preset
    }

    override suspend fun presetUpdate(name: String): ColorCurvePreset {
        val preset = ColorCurvePreset(name, points.value)
        presetRepository.savePreset(preset)
        return preset
    }

    override suspend fun presetDelete(preset: ColorCurvePreset) = presetRepository.deletePreset(preset)

    override fun presetSelect(preset: ColorCurvePreset) {
        presets.value.firstOrNull { it.name == preset.name }?.let {
            onPointsChange(it.points)
        }
    }

}

class LevelsPresetsState(
    private val presetRepository: ColorLevelsPresetRepository,
    private val config: StateFlow<ColorLevelChannels>,
    private val onChange: (ColorLevelChannels) -> Unit,
    appNotifications: AppNotifications,
    coroutineScope: CoroutineScope,
) : PresetsState<ColorLevelsPreset>(
    appNotifications,
    coroutineScope
) {
    override suspend fun getPresets(): List<ColorLevelsPreset> {
        return presetRepository.getPresets()
    }

    override suspend fun presetSave(name: String): ColorLevelsPreset {
        val preset = ColorLevelsPreset(name, config.value)
        presetRepository.savePreset(preset)
        return preset
    }

    override suspend fun presetUpdate(name: String): ColorLevelsPreset {
        val preset = ColorLevelsPreset(name, config.value)
        presetRepository.savePreset(preset)
        return preset
    }

    override suspend fun presetDelete(preset: ColorLevelsPreset) = presetRepository.deletePreset(preset)

    override fun presetSelect(preset: ColorLevelsPreset) {
        presets.value.firstOrNull { it.name == preset.name }?.let {
            onChange(it.channels)
        }
    }

}
