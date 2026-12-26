// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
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
    implementation(projects.komeliaInfra.onnxruntime.jvm)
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
