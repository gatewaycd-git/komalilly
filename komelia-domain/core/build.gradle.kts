// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget


plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.parcelize)
    alias(libs.plugins.androidLint)
}

group = "io.github.snd-r.komelia.domain.core"
version = "unspecified"

// fork: F-Droid's build leaves Find details out (it asks online services that aren't free software)
val hasFindDetails = providers.gradleProperty("snd.android.variant").orNull?.trim('"')?.lowercase() != "fdroid"
if (!hasFindDetails) layout.buildDirectory = layout.projectDirectory.dir("build/fdroid") // never mixed with the other

// fork: the version the app shows (Settings > Advanced, the fault log) is written from gradle/libs.versions.toml,
// the same line Android's versionName and the desktop packages take, so it can never be left behind again
val generateAppVersion by tasks.registering {
    val version = libs.versions.app.version.get()
    val out = layout.buildDirectory.dir("generated/appVersion/kotlin")
    inputs.property("version", version)
    outputs.dir(out)
    doLast {
        val file = out.get().file("snd/komelia/updates/AppVersionName.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            "// Written by komelia-domain/core/build.gradle.kts from gradle/libs.versions.toml: do not edit.\n" +
                "package snd.komelia.updates\n\ninternal const val APP_VERSION_NAME = \"$version\"\n"
        )
    }
}

kotlin {
    android {
        namespace = "io.github.snd_r.komelia.domain.core"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget = JvmTarget.JVM_17 }
    }

    jvm { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
    }
    compilerOptions.freeCompilerArgs.add("-Xexpect-actual-classes")

    sourceSets {
        all {
            languageSettings.optIn("kotlin.ExperimentalStdlibApi")
            languageSettings.optIn("kotlin.ExperimentalUnsignedTypes")
            languageSettings.optIn("kotlin.time.ExperimentalTime")
            languageSettings.optIn("kotlin.uuid.ExperimentalUuidApi")
            languageSettings.optIn("kotlin.js.ExperimentalWasmJsInterop")
        }
        commonMain {
            kotlin.srcDir(if (hasFindDetails) "src/findDetails/kotlin" else "src/noFindDetails/kotlin")
            kotlin.srcDir(generateAppVersion)
        }
        if (hasFindDetails) jvmTest { kotlin.srcDir("src/jvmTest/findDetails") }
        // fork: the scanned PDF that both modules' tests read
        jvmTest { resources.srcDir(rootProject.file("komelia-domain/offline/src/jvmTest/resources")) }
        // fork (19 Dec): Java code that the desktop and Android builds share (reading a server's certificate)
        jvmMain { kotlin.srcDir("src/jvmAndAndroid/kotlin") }
        androidMain { kotlin.srcDir("src/jvmAndAndroid/kotlin") }
        commonMain.dependencies {
            api(projects.komeliaDomain.komgaApi)
            if (hasFindDetails) api(projects.komeliaDomain.finder)
            api(projects.komeliaDomain.offline)
            api(projects.komeliaInfra.database.transaction)
            api(projects.komeliaInfra.imageDecoder.shared)
            api(projects.komeliaInfra.onnxruntime.api)

            implementation(libs.kotlin.logging)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.core)

            implementation(libs.cache4k)
            api(libs.coil)
            implementation(libs.coil.compose)
            implementation(libs.coil.network.ktor3)
            implementation(libs.filekit.core)
            api(libs.komf.client)
            api(libs.komga.client)
            api(libs.ktor.client.core)
            api(libs.ktor.client.content.negotiation)
            api(libs.ktor.client.encoding)
            api(libs.ktor.serialization.kotlinx.json)
            implementation(libs.ksoup)
            implementation(libs.markdown)
            implementation(libs.reorderable)
            implementation(libs.richEditor.compose)
        }

        androidMain.dependencies {
            implementation(libs.androidx.appcompat)
            implementation(libs.commons.compress)
            api(libs.ktor.client.okhttp)
            api(libs.logback.android)
            api(libs.okhttp)
            api(libs.okhttp.logging.interceptor)
            implementation(libs.slf4j.api)
            implementation(projects.komeliaInfra.imageDecoder.vips)
            implementation(projects.komeliaInfra.onnxruntime.jvm)
        }

        jvmMain.dependencies {
            implementation(libs.commons.compress)
            api(libs.directories)
            // fork: its types are in what LinuxSecretService calls; the version third_party/secret-service uses
            implementation(libs.dbus.java.core)
            implementation(libs.java.keyring)
            implementation(libs.jbr.api)
            implementation(libs.pdfbox) // fork: draws Komga's PDF pages (DesktopPdfPageDrawer)
            api(libs.ktor.client.okhttp)
            api(libs.logback.core)
            api(libs.logback.classic)
            api(libs.okhttp)
            api(libs.okhttp.logging.interceptor)
            implementation(libs.secret.service)
            implementation(libs.slf4j.api)
            implementation(projects.komeliaInfra.imageDecoder.vips)
            implementation(projects.komeliaInfra.onnxruntime.jvm)
        }

        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            // fork: a real HTTP refusal (403) for the Find details tests
            implementation(libs.ktor.client.okhttp)
        }
    }
}
