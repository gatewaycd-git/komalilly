// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.settings

import kotlinx.browser.localStorage
import kotlinx.browser.window
import org.w3c.dom.set
import snd.komelia.db.AppSettings
import snd.komelia.db.EpubReaderSettings
import snd.komelia.db.ImageReaderSettings
import snd.komelia.db.KomfSettings
import snd.komelia.db.LocalStorageJson
import snd.komelia.image.UpsamplingMode

const val APP_SETTINGS_KEY = "appSettings"
const val IMAGE_READER_KEY = "imageReader"
const val EPUB_READER_KEY = "epubReader"
const val KOMF_SETTINGS_KEY = "komfSettings"

class LocalStorageSettingsRepository {
    val json = LocalStorageJson.json

    fun getSettings(): AppSettings {
        return localStorage.getItem(APP_SETTINGS_KEY)
            ?.let { json.decodeFromString<AppSettings>(it) }
            ?: AppSettings()
    }

    fun saveAppSettings(settings: AppSettings) {
        localStorage[APP_SETTINGS_KEY] = json.encodeToString(settings)
    }

    fun getImageReaderSettings(): ImageReaderSettings {
        return localStorage.getItem(IMAGE_READER_KEY)
            ?.let { json.decodeFromString<ImageReaderSettings>(it) }
            ?: ImageReaderSettings(upsamplingMode = UpsamplingMode.CATMULL_ROM)
    }

    fun saveImageReaderSettings(settings: ImageReaderSettings) {
        localStorage[IMAGE_READER_KEY] = json.encodeToString(settings)
    }

    fun getEpubReaderSettings(): EpubReaderSettings {
        return localStorage.getItem(EPUB_READER_KEY)
            ?.let { json.decodeFromString<EpubReaderSettings>(it) }
            ?: EpubReaderSettings()
    }

    fun saveEpubReaderSettings(settings: EpubReaderSettings) {
        localStorage[EPUB_READER_KEY] = json.encodeToString(settings)
    }

    fun getKomfSettings(): KomfSettings {
        return localStorage.getItem(KOMF_SETTINGS_KEY)
            ?.let { json.decodeFromString<KomfSettings>(it) }
            ?: KomfSettings(remoteUrl = window.location.href)
    }

    fun saveKomfSettings(settings: KomfSettings) {
        localStorage[KOMF_SETTINGS_KEY] = json.encodeToString(settings)
    }
}