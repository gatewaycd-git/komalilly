// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.extraProperties

plugins {
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.aboutLibraries)
}

// fork: the libraries the Android app ships, with their licences, for Settings > Advanced > Open-source licences.
// Re-run after changing dependencies: ./gradlew :komelia-app:androidApp:exportLibraryDefinitions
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


dependencies {
    implementation(projects.komeliaApp.shared)
    implementation(projects.komeliaUi)
    implementation(projects.komeliaDomain.core)
    implementation(projects.komeliaDomain.offline)
    implementation(projects.komeliaInfra.database.shared)
    implementation(projects.komeliaInfra.database.transaction)
    implementation(projects.komeliaInfra.webview)
    implementation(projects.komeliaInfra.database.sqlite)
    implementation(projects.komeliaInfra.onnxruntime.jvm)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.window)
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

android {
    namespace = "io.github.snd_r.komelia"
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
        versionCode = libs.versions.android.versionCode.get().toInt()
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
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
