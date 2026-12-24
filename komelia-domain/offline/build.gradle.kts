// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidLint)
}

group = "io.github.snd-r.komelia.offline"
version = "unspecified"

kotlin {

    android {
        namespace = "io.github.snd_r.komelia.offline"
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
        }
        commonMain.dependencies {
            implementation(projects.komeliaDomain.komgaApi)
            implementation(projects.komeliaInfra.database.transaction)
            implementation(projects.komeliaInfra.imageDecoder.shared)

            implementation(libs.filekit.core)
            implementation(libs.coil)
            implementation(libs.kotlin.logging)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.io.core)
            implementation(libs.kotlinx.serialization.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.komga.client)
            implementation(libs.ksoup) // reads local EPUBs' package and navigation files
            implementation(libs.komf.client)
            implementation(libs.ktor.client.core)
        }

        androidMain.dependencies {
            implementation(projects.komeliaInfra.rar)
            implementation(libs.commons.compress)
            implementation(libs.androidx.documentfile)
            implementation(libs.androidx.workManager)
            implementation(libs.androidx.workManager.ktx)
        }

        jvmMain.dependencies {
            implementation(libs.commons.compress)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.pdfbox)
            runtimeOnly(libs.pdfbox.jbig2) // fork: black-and-white scans in PDFs; PDFBox finds it by itself
            implementation(projects.komeliaInfra.jni)
            implementation(projects.komeliaInfra.rar)
        }

        jvmTest { resources.srcDir(rootProject.file("komelia-infra/rar/src/jvmTest/resources")) }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}



// the tests with CBR files need komelia_rar for this computer (see komelia-infra/rar); without it they are left out
tasks.withType<Test>().configureEach {
    systemProperty("java.library.path", rootProject.file("komelia-infra/rar/build/native").path)
}
