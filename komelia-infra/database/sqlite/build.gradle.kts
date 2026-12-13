// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.jetbrainsCompose)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidLint)
}

group = "io.github.snd_r.komelia.db.sqlite"
version = "unspecified"

// fork: F-Droid's build leaves Find details out (see komelia-ui)
val hasFindDetails = providers.gradleProperty("snd.android.variant").orNull?.trim('"')?.lowercase() != "fdroid"
if (!hasFindDetails) layout.buildDirectory = layout.projectDirectory.dir("build/fdroid") // never mixed with the other

kotlin {
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    android {
        namespace = "io.github.snd_r.komelia.infra.database.sqlite"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget = JvmTarget.JVM_17 }
        androidResources { enable = true }
    }

    sourceSets {
        all {
            languageSettings.optIn("kotlin.time.ExperimentalTime")
            languageSettings.optIn("kotlin.uuid.ExperimentalUuidApi")
        }
        if (hasFindDetails) jvmTest { kotlin.srcDir("src/jvmTest/findDetails") }
        commonMain.dependencies {
            implementation(projects.komeliaDomain.core)
            implementation(projects.komeliaDomain.offline)
            implementation(projects.komeliaDomain.komgaApi)
            implementation(projects.komeliaInfra.database.shared)
            implementation(projects.komeliaInfra.imageDecoder.shared)

            implementation(libs.compose.runtime)
            implementation(libs.compose.resources)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.filekit.core)
            implementation(libs.exposed.core)
            implementation(libs.exposed.jdbc)
            implementation(libs.exposed.json)
            implementation(libs.exposed.kotlin.datetime)
            implementation(libs.hikariCP)
            implementation(libs.flyway.core)
            // fork: Flyway brings Jackson 2.15.2, which has known weaknesses
            implementation(project.dependencies.platform(libs.jackson.bom))
            implementation(libs.sqlite.xerial.jdbc)
            implementation(libs.kotlin.logging)
        }
        jvmTest { resources.srcDir(rootProject.file("komelia-infra/rar/src/jvmTest/resources")) }
        // fork: integration tests of downloads and sync against a real database and a fake Komga server
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.komga.client)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.pdfbox) // builds test PDFs for the local library scanner
        }
    }
}

// fork: the tests with CBR files need komelia_rar for this computer (see komelia-infra/rar); without it they are left out
tasks.withType<Test>().configureEach {
    systemProperty("java.library.path", rootProject.file("komelia-infra/rar/build/native").path)
}

// fork: create() instead of the deprecated "by configurations.creating" delegate (same configuration)
val sqliteExtract: Configuration = configurations.create("sqliteExtract")
dependencies { sqliteExtract(libs.sqlite.xerial.jdbc) }
tasks.register<Sync>("android-arm64-ExtractSqliteLib") {
    val sqliteJar = configurations.getByName("sqliteExtract").first()
    val file = zipTree(sqliteJar.absolutePath)
        .matching { include("org/sqlite/native/Linux-Android/aarch64/libsqlitejdbc.so") }
        .singleFile
    from(file)
    into("$projectDir/src/androidMain/jniLibs/arm64-v8a")
}

tasks.register<Sync>("android-armv7a-ExtractSqliteLib") {
    val sqliteJar = configurations.getByName("sqliteExtract").first()
    val file = zipTree(sqliteJar.absolutePath)
        .matching { include("org/sqlite/native/Linux-Android/arm/libsqlitejdbc.so") }
        .singleFile
    from(file)
    into("$projectDir/src/androidMain/jniLibs/armeabi-v7a")
}

tasks.register<Sync>("android-x86_64-ExtractSqliteLib") {
    val sqliteJar = configurations.getByName("sqliteExtract").first()
    val file = zipTree(sqliteJar.absolutePath)
        .matching { include("org/sqlite/native/Linux-Android/x86_64/libsqlitejdbc.so") }
        .singleFile
    from(file)
    into("$projectDir/src/androidMain/jniLibs/x86_64")
}

tasks.register<Sync>("android-x86-ExtractSqliteLib") {
    val sqliteJar = configurations.getByName("sqliteExtract").first()
    val file = zipTree(sqliteJar.absolutePath)
        .matching { include("org/sqlite/native/Linux-Android/x86/libsqlitejdbc.so") }
        .singleFile
    from(file)
    into("$projectDir/src/androidMain/jniLibs/x86")
}
