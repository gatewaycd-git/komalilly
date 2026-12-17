// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// Records the app's baseline profile: Android's tool walks Home, Browse, a series and the readers on a device or
// emulator that is signed in to the test server, and writes which code runs. record.sh puts the result into
// komelia-app/androidApp/src/main/baseline-prof.txt. How: record.sh, next to this file.
plugins {
    alias(libs.plugins.androidTest)
}

android {
    namespace = "app.komalilly.baselineprofile"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    targetProjectPath = ":komelia-app:androidApp"
    experimentalProperties["android.experimental.self-instrumenting"] = true

    defaultConfig {
        minSdk = 28    // the profile recorder's own
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.benchmark.macro)
    implementation(libs.androidx.test.junit)
    implementation(libs.androidx.uiautomator)
}
