// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.jni

import dev.dirs.ProjectDirectories
import java.nio.file.Path
import kotlin.io.path.Path

/** Where the desktop app keeps things. Its own folders: it shared the original Komelia's before. */
object DesktopFolders {
    /** Windows: %APPDATA%\Komalilly\data. Another folder can be set for test runs (-Dkomalilly.data.dir). */
    val data: Path = Path(
        System.getProperty("komalilly.data.dir")
            ?: ProjectDirectories.from("app", "", "Komalilly").dataDir
    )

    /** The original Komelia's, which earlier Komalilly versions used too. */
    val komeliaData: Path = Path(
        System.getProperty("komalilly.old.data.dir")
            ?: ProjectDirectories.from("io.github.snd-r.komelia", "", "Komelia").dataDir
    )

    /** Covers, pages and unpacked native libraries: can be deleted at any time. */
    val temp: Path = Path(System.getProperty("java.io.tmpdir")).resolve("komalilly")
}
