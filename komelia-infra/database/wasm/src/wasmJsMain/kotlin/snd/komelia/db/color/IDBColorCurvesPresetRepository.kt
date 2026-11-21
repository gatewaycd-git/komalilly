// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.color

import com.juul.indexeddb.Database
import snd.komelia.color.ColorCurvePreset
import snd.komelia.color.repository.ColorCurvePresetRepository
import snd.komelia.db.Key
import snd.komelia.db.color.jsModel.JsColorCurvePreset
import snd.komelia.db.color.jsModel.toColorCurvePreset
import snd.komelia.db.color.jsModel.toJs
import snd.komelia.db.COLOR_CURVE_PRESETS


@Suppress("UNCHECKED_CAST")
class IDBColorCurvesPresetRepository(private val database: Database) : ColorCurvePresetRepository {

    override suspend fun getPresets(): List<ColorCurvePreset> {
        return database.transaction(COLOR_CURVE_PRESETS) {
            (objectStore(COLOR_CURVE_PRESETS).getAll() as JsArray<JsColorCurvePreset>)
                .toList()
                .map { it.toColorCurvePreset() }
        }
    }

    override suspend fun savePreset(preset: ColorCurvePreset) {
        database.writeTransaction(COLOR_CURVE_PRESETS) {
            objectStore(COLOR_CURVE_PRESETS).put(preset.toJs(), Key(preset.name))
        }
    }

    override suspend fun deletePreset(preset: ColorCurvePreset) {
        database.writeTransaction(COLOR_CURVE_PRESETS) {
            objectStore(COLOR_CURVE_PRESETS).delete(Key(preset.name))
        }
    }
}