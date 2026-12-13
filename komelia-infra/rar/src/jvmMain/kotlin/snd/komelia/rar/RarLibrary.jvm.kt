// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import snd.jni.SharedLibrariesLoader

internal actual fun loadNativeRarLibrary() {
    SharedLibrariesLoader.loadLibrary("komelia_rar")
}
