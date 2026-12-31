// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.jetbrainsCompose)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.aboutLibrariesJvm)
}

// fork: the libraries the desktop app ships, with their licences, for Settings > Advanced > Open-source licences.
// Re-run after changing dependencies: ./gradlew :komelia-app:desktopApp:exportLibraryDefinitions
aboutLibraries {
    export {
        outputFile = rootProject.file("komelia-ui/src/commonMain/composeResources/files/aboutlibraries-desktop.json")
        prettyPrint = true
        excludeFields.addAll("developers", "funding", "description", "organization", "scm")
    }
    collect {
        fetchRemoteLicense = false
        fetchRemoteFunding = false
    }
}

group = "app.komalilly"
version = libs.versions.app.version.get()

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}
java {
    targetCompatibility = JavaVersion.VERSION_17
    sourceCompatibility = JavaVersion.VERSION_17
}

dependencies {

    implementation(projects.komeliaApp.shared)
    implementation(projects.komeliaUi)
    implementation(projects.komeliaDomain.core)
    implementation(projects.komeliaDomain.offline)
    implementation(projects.komeliaInfra.database.shared)
    implementation(projects.komeliaInfra.database.transaction)
    implementation(projects.komeliaInfra.webview)
    implementation(projects.komeliaInfra.database.sqlite)
    implementation(projects.komeliaInfra.imageDecoder.vips)
    implementation(projects.komeliaInfra.jni)
    implementation(libs.kotlin.logging)
    implementation(libs.kotlinx.coroutines.core)

    implementation(libs.jbr.api)
    implementation(libs.filekit.core)

    // fork: DrawingLibraryCheckTest
    testImplementation(libs.kotlin.test)
}

compose.desktop {
    application {
        mainClass = "snd.komelia.MainKt"

        jvmArgs += listOf(
            "-XX:+UnlockExperimentalVMOptions",
            "-XX:+UseShenandoahGC",
            "-XX:ShenandoahGCHeuristics=compact",
            "-XX:ConcGCThreads=1",
            "-XX:TrimNativeHeapInterval=60000",
        )

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Deb)
            packageName = "Komalilly"
            packageVersion = libs.versions.app.version.get()
            // fork (20 Dec): Windows shows this as the app's name (Open with, Task Manager)
            description = "Komalilly"
            vendor = "Komalilly"
            appResourcesRootDir.set(
                project.projectDir.resolve("desktopUnpackedResources")
            )
            // fork (24 Dec): jdk.unsupported is looked for by PDFBox, which logs an error without it
            modules("jdk.security.auth", "java.sql", "jdk.unsupported")

            windows {
                menu = true
                upgradeUuid = "8F6C2A1E-3B7D-4E59-9A0C-5D1B7E2F4C83" // fork: own installer identity, so it never replaces upstream Komelia
                iconFile.set(project.file("src/main/resources/ic_launcher.ico"))
                // fork (20 Dec, owner's choice): comics and EPUBs open in Komalilly from the file manager; not PDF.
                // Windows keeps a default app the user chose; Komalilly is added to "Open with"
                fileAssociation("application/vnd.comicbook+zip", "cbz", "Comic book (CBZ)")
                fileAssociation("application/vnd.comicbook-rar", "cbr", "Comic book (CBR)")
                fileAssociation("application/x-cb7", "cb7", "Comic book (CB7)")
                fileAssociation("application/x-cbt", "cbt", "Comic book (CBT)")
                fileAssociation("application/epub+zip", "epub", "EPUB book")
            }

            linux {
                iconFile.set(project.file("src/main/resources/ic_launcher.png"))
            }
        }

        buildTypes.release.proguard {
            version.set("7.9.1")
            optimize.set(false)
            configurationFiles.from(project.file("desktop.pro"))
        }
    }
}

// fork (29 Dec): the app starts in about half the time: see QuickStart
tasks.withType<AbstractJPackageTask>().named { it == "createReleaseDistributable" }.configureEach {
    val classes = layout.projectDirectory.file("quick-start-classes.txt")
    inputs.file(classes)
    val image = destinationDir.dir(packageName)
    doLast { QuickStart(image.get().asFile, classes.asFile, temporaryDir).prepare() }
}

// the Java that goes into the app is the one the build runs with. Gradle keeps the last one it made and doesn't see by itself
// that this one is another patch version, so an installer could go out with an older Java
tasks.named { it == "createRuntimeImage" }.configureEach { inputs.property("java", System.getProperty("java.runtime.version")) }

// the installer packs that app; by itself it would make one of its own, without the above
tasks.withType<AbstractJPackageTask>().named { it == "packageReleaseMsi" }.configureEach {
    dependsOn("createReleaseDistributable")
    appImage.set(layout.buildDirectory.dir(packageName.map { "compose/binaries/main-release/app/$it" }))
}

/**
 * What makes the packaged app start faster:
 * - an archive of the classes it uses, ready to be mapped into memory (Java's class data sharing). Without one, Java
 *   reads and checks some 15,000 classes at each start. The app runs without it too, only slower;
 * - SQLite's library as a file of the app: its driver unpacked it into the temporary folder at every start, where a
 *   virus scanner checks it each time.
 *
 * [classes]: the names of the classes, from runs of the app; packaging/quick-start-classes.py makes it again. One that
 * is gone or new since is left out or loaded as before.
 */
class QuickStart(private val image: File, private val classes: File, private val temp: File) {
    private val windows = File.separatorChar == '\\'
    private val appDir = if (windows) image.resolve("app") else image.resolve("lib/app")
    private val runtime = if (windows) image.resolve("runtime") else image.resolve("lib/runtime")
    private val config = appDir.listFiles().orEmpty().single { it.extension == "cfg" }

    fun prepare() {
        val archive = appDir.resolve("classes.jsa")
        unpackSqlite()
        makeArchive(archive)
        val options = listOf(
            "-XX:SharedArchiveFile=\$APPDIR${File.separator}${archive.name}",
            "-Dorg.sqlite.lib.path=\$APPDIR",
            "-Dorg.sqlite.lib.name=${sqliteLibrary()}",
        )
        val marker = "[JavaOptions]"
        val text = config.readText()
        check(marker in text) { "no $marker in $config" }
        config.setWritable(true)
        config.writeText(text.replaceFirst(marker, marker + options.joinToString("") { "\njava-options=$it" }))
    }

    private fun sqliteLibrary() = if (windows) "sqlitejdbc.dll" else "libsqlitejdbc.so"

    private fun unpackSqlite() {
        val jar = appDir.listFiles().orEmpty().single { it.name.startsWith("sqlite-jdbc") }
        val inJar = "org/sqlite/native/${if (windows) "Windows" else "Linux"}/x86_64/${sqliteLibrary()}"
        ZipFile(jar).use { zip ->
            val entry = checkNotNull(zip.getEntry(inJar)) { "no $inJar in $jar" }
            appDir.resolve(sqliteLibrary()).outputStream().use { out -> zip.getInputStream(entry).copyTo(out) }
        }
    }

    /**
     * Java takes the archive only if the jars it was made from are still where they were, of the same size and date.
     * So it is made from copies dated 1970, and then the folder where the package puts the app is written into it,
     * without the dates: an .msi shifts them in another time zone. See [fitToInstalled].
     */
    private fun makeArchive(archive: File) {
        val prefix = "app.classpath="
        val jars = config.readLines().filter { it.startsWith(prefix) }
            .map { appDir.resolve(it.removePrefix(prefix).substringAfterLast('\\').substringAfterLast('/')) }
        val copies = temp.resolve("jars").apply { deleteRecursively(); mkdirs() }
        val undated = jars.map { jar ->
            jar.copyTo(copies.resolve(jar.name)).also { check(it.setLastModified(0)) { "the date of $it can't be set" } }
        }
        // the app's own Java, as only the very same one takes the archive; it has no "java" command, which is lent
        val command = if (windows) "java.exe" else "java"
        val java = runtime.resolve("bin/$command")
        val lent = !java.exists()
        if (lent) {
            java.parentFile.mkdirs()
            File(System.getProperty("java.home")).resolve("bin/$command").copyTo(java)
            java.setExecutable(true)
        }
        try {
            run(java, undated, "-Xshare:dump", "-XX:SharedClassListFile=${classes.path}", archiveOption(archive))
            // whole, and taken with the app's jars where and as they are: ends with an error if not
            run(java, jars, "-Xshare:on", "-XX:+VerifySharedSpaces", archiveOption(archive), "-version")
            archive.setWritable(true) // Java leaves it read-only
            fitToInstalled(archive, copies.path + File.separator, jars.size)
        } finally {
            if (lent) java.delete()
            copies.deleteRecursively()
        }
    }

    /**
     * The jars' folder in the archive, [built], becomes the one of the installed app, made as long with "/" after it,
     * which changes nothing; their date becomes 0, "none". An app put anywhere else (AppImage, .tar.gz) starts without
     * the archive, as it did before.
     */
    private fun fitToInstalled(archive: File, built: String, jars: Int) {
        val installed = if (windows) "C:\\Program Files\\Komalilly\\app\\" else "/opt/komalilly/lib/app/"
        check(built.length >= installed.length) { "build in a folder with a longer path than $installed" }
        val bytes = archive.readBytes()
        val folders = bytes.replaceAll(
            built.toByteArray(), installed.padEnd(built.toByteArray().size, File.separatorChar).toByteArray()
        )
        check(folders >= jars) { "only $folders of $jars jars found in the class archive" }
        if (windows) {
            // Java counts from 1601 there, so 1970 isn't 0 as on Linux but this many 100 ns
            val year1970 = ByteBuffer.allocate(Long.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
                .putLong(116_444_736_000_000_000).array()
            val dates = bytes.replaceAll(year1970, ByteArray(Long.SIZE_BYTES))
            check(dates == jars) { "$dates dates for $jars jars found in the class archive" }
        }
        archive.writeBytes(bytes)
    }

    /** Puts [new] in the place of each [old], which is as long; how many there were. */
    private fun ByteArray.replaceAll(old: ByteArray, new: ByteArray): Int {
        var found = 0
        var at = 0
        while (at <= size - old.size) {
            if (this[at] == old[0] && old.indices.all { this[at + it] == old[it] }) {
                new.copyInto(this, at)
                found++
                at += old.size
            } else at++
        }
        return found
    }

    private fun archiveOption(archive: File) = "-XX:SharedArchiveFile=${archive.path}"

    private fun run(java: File, jars: List<File>, vararg options: String) {
        val classpath = temp.resolve("classpath")
        val paths = jars.joinToString(File.pathSeparator) { it.path }.replace("\\", "\\\\")
        classpath.writeText("-cp \"$paths\"\n")
        val log = temp.resolve("archive.log")
        val ended = ProcessBuilder(java.path, "@${classpath.path}", *options)
            .redirectErrorStream(true).redirectOutput(log).start().waitFor()
        check(ended == 0) { "the class archive wasn't made or isn't taken (Java ended with $ended), see $log" }
    }
}

tasks.withType<Zip>().named {
    it.matches(Regex("package(Release)?UberJarForCurrentOS"))
}.configureEach {
    exclude("META-INF/*.RSA", "META-INF/*.SF", "META-INF/*.DSA")
}

// fork (24 Dec): the tests of PDFs and archives, run on the release build's jars. What a library finds by name only is
// taken for unused and left out of them unless desktop.pro keeps it, and tests of the full code can't see that.
tasks.register<Test>("releaseJarsTest") {
    group = "verification"
    description = "Runs the tests of PDFs and archives on the jars of the release build"
    dependsOn("proguardReleaseJars", ":komelia-domain:offline:jvmTestClasses")
    val offlineBuild = rootProject.file("komelia-domain/offline/build")
    val releaseJars = fileTree(layout.buildDirectory.dir("compose/tmp/main-release/proguard")) { include("*.jar") }
    val testTools = configurations.testRuntimeClasspath.get()
        .filter { it.name.startsWith("kotlin-test") || it.name.startsWith("junit") || it.name.startsWith("hamcrest") }
    testClassesDirs = files(offlineBuild.resolve("classes/kotlin/jvm/test"))
    classpath = testClassesDirs + files(offlineBuild.resolve("processedResources/jvm/test")) + releaseJars + testTools
    // a CBR needs komelia_rar for this computer; the test of one is left out without it, and nobody would notice here
    val rarLibrary = rootProject.file("komelia-infra/rar/build/native")
    systemProperty("java.library.path", rarLibrary.path)
    doFirst {
        if (rarLibrary.list().isNullOrEmpty()) throw GradleException(
            "The release build's CBR test needs komelia_rar in $rarLibrary: " +
                "packaging/build-rar-windows.sh builds it on Windows, .gitea/ci/build-rar.sh on Linux"
        )
    }
    filter {
        includeTestsMatching("*.PdfBoxExtractorTest")
        includeTestsMatching("*.LocalArchiveReaderTest")
    }
}
