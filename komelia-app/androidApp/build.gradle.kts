// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.extraProperties

plugins {
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.aboutLibraries)
}

// fork: the libraries the Android app ships, with their licences, for Settings > Advanced > Open-source licences.
// Re-run after changing dependencies: ./gradlew :komelia-app:androidApp:exportLibraryDefinitionsRelease
aboutLibraries {
    export {
        outputFile = rootProject.file("komelia-ui/src/commonMain/composeResources/files/aboutlibraries.json")
        prettyPrint = true
        excludeFields.addAll("developers", "funding", "description", "organization", "scm")
    }
    collect {
        fetchRemoteLicense = false
        fetchRemoteFunding = false
    }
}

group = "io.github.snd-r.komelia"
version = libs.versions.app.version.get()

// fork: Android's version code, from the same line as the version: 1.2.63 is 1002063. Feature and Patch have three digits
// each: one more and the code would be another version's, and Android only updates to a higher one
val androidVersionCode = libs.versions.app.version.get().let { name ->
    val parts = name.split(".").map { it.toIntOrNull() ?: -1 }
    require(parts.size == 3 && parts[0] in 0..2000 && parts[1] in 0..999 && parts[2] in 0..999) {
        "app-version $name in gradle/libs.versions.toml: it has to be Major.Feature.Patch, the last two up to 999"
    }
    parts[0] * 1_000_000 + parts[1] * 1_000 + parts[2]
}


dependencies {
    implementation(projects.komeliaApp.shared)
    implementation(projects.komeliaUi)
    implementation(projects.komeliaDomain.core)
    implementation(projects.komeliaDomain.offline)
    implementation(projects.komeliaInfra.imageDecoder.vips)
    implementation(projects.komeliaInfra.database.shared)
    implementation(projects.komeliaInfra.database.transaction)
    implementation(projects.komeliaInfra.webview)
    implementation(projects.komeliaInfra.database.sqlite)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.window)
    // fork: puts the baseline profile (src/main/baseline-prof.txt) in place where the app store does not
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.workManager)
    implementation(libs.androidx.workManager.ktx)
    implementation(libs.kotlin.logging)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.filekit.core)
    implementation(libs.filekit.dialogs)

}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

enum class AndroidVariant {
    STANDALONE,
    FDROID,
    PLAY
}

val androidVariant = runCatching {
    AndroidVariant.valueOf(
        (project.extraProperties["snd.android.variant"] as String).trim('"').uppercase()
    )
}.getOrDefault(AndroidVariant.STANDALONE)

// fork: the release signing key. It never enters the repo: the Gradle property or environment variable
// komalilly.signing / KOMALILLY_SIGNING names a properties file kept with the key (storeFile, storePassword, keyAlias,
// keyPassword; a relative storeFile is next to that file). Not set: the release APK is left unsigned, as before.
// Set but unusable: the build stops and says why, rather than quietly shipping an unsigned or debug-signed APK.
val releaseSigning: Properties? = run {
    val path = (project.findProperty("komalilly.signing") as String?) ?: System.getenv("KOMALILLY_SIGNING")
    if (path.isNullOrBlank()) return@run null
    val file = File(path.trim().trim('"'))
    if (!file.isFile) throw GradleException("Signing settings not found at $file (from komalilly.signing).")
    val props = Properties().apply { file.inputStream().use { load(it) } }
    val missing = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
        .filter { props.getProperty(it).isNullOrBlank() }
    if (missing.isNotEmpty()) throw GradleException("Signing settings in $file lack: ${missing.joinToString()}.")
    val store = File(props.getProperty("storeFile")).let { if (it.isAbsolute) it else File(file.parentFile, it.path) }
    if (!store.isFile) throw GradleException("The key file named in $file isn't there: $store")
    props.setProperty("storeFile", store.absolutePath)
    props
}

android {
    namespace = "io.github.snd_r.komelia"
    releaseSigning?.let { props ->
        signingConfigs.create("release") {
            storeFile = File(props.getProperty("storeFile"))
            storePassword = props.getProperty("storePassword")
            keyAlias = props.getProperty("keyAlias")
            keyPassword = props.getProperty("keyPassword")
        }
    }
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    val manifestFile = when (androidVariant) {
        AndroidVariant.STANDALONE -> "AndroidManifest.xml"
        AndroidVariant.FDROID -> "AndroidManifestFdroid.xml"
        AndroidVariant.PLAY -> "AndroidManifestPlay.xml"
    }
    sourceSets["main"].manifest.srcFile("src/main/$manifestFile")
    // fork: each build has a launcher icon of its own
    sourceSets["main"].res.srcDirs("src/main/res", "src/${androidVariant.name.lowercase()}/res")

    buildFeatures {
        buildConfig = true
    }
    defaultConfig {
        // own app ids so the fork installs next to the official Komelia (different signing key), and each build
        // next to the others, told apart by their icons; once published an id can't change
        applicationId = when (androidVariant) {
            AndroidVariant.STANDALONE -> "app.komalilly"
            AndroidVariant.FDROID -> "app.komalilly.meadow"
            AndroidVariant.PLAY -> "app.komalilly.garden"
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = androidVersionCode
        versionName = libs.versions.app.version.get()

        val enableSelfUpdates = when (androidVariant) {
            AndroidVariant.STANDALONE -> "true"
            AndroidVariant.FDROID -> "false"
            AndroidVariant.PLAY -> "false"
        }
        buildConfigField("boolean", "ENABLE_SELF_UPDATES", enableSelfUpdates)

        // fork: only what the app's own native libraries are built for. Libraries bring a few for 32-bit processors,
        // which would let the app be installed there and fail. -Psnd.android.abi=arm64-v8a makes a smaller APK
        ndk {
            abiFilters += (project.findProperty("snd.android.abi") as String?)?.split(",")
                ?: listOf("arm64-v8a", "x86_64")
        }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1,README.txt}"
            // fork: SQLite for other systems; Android's is among the native libraries
            excludes += "/org/sqlite/native/**"
            pickFirsts += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }
    }
    dependenciesInfo {
        if (androidVariant != AndroidVariant.PLAY) {
            includeInApk = false
            includeInBundle = false
        }
    }
    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true

            // required by playstore. helps to reduce apk/bundle size
            // saves 185KB but mangles stacktraces
            val obfuscationRule = when (androidVariant) {
                AndroidVariant.STANDALONE, AndroidVariant.FDROID -> "dont_obfuscate.pro"
                AndroidVariant.PLAY -> null
            }

            setProguardFiles(
                listOfNotNull(
                    getDefaultProguardFile("proguard-android-optimize.txt"),
                    obfuscationRule,
                    "android.pro",
                )
            )
        }
        // fork: a release build that isn't shrunk or obfuscated, signed with the debug key, for recording the baseline
        // profile (komelia-app/baselineprofile). R8 renames the profile's rules itself when it shrinks the real one.
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
            isShrinkResources = false
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
