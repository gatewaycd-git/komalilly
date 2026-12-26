import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.androidLint)
}

group = "app.komalilly.infra.rar"
version = "unspecified"

kotlin {
    android {
        namespace = "app.komalilly.infra.rar"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget = JvmTarget.JVM_17 }
    }

    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(projects.komeliaInfra.jni)
            implementation(libs.commons.compress)
            implementation(libs.xz) // commons-compress needs it for 7z
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

// the tests that unpack need komelia_rar for this computer in build/native (README.md says how to build it); without
// it they are left out
tasks.withType<Test>().configureEach {
    systemProperty("java.library.path", layout.buildDirectory.dir("native").get().asFile.path)
}
