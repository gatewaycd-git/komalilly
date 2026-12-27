// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
import org.apache.commons.io.IOUtils
import org.apache.tools.ant.taskdefs.condition.Os
import org.gradle.api.file.DuplicatesStrategy.EXCLUDE
import java.io.FileOutputStream
import java.util.zip.GZIPOutputStream

plugins {
    // this is necessary to avoid the plugins to be loaded multiple times
    // in each subproject's classloader
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidTest) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.androidLint) apply false
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.jetbrainsCompose) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.parcelize) apply false
    alias(libs.plugins.detekt)
}

// fork: one lint task for all of the app's own Kotlin (not third_party, not generated code). Issues that were
// already there when the linter was added are listed in config/detekt/baseline.xml and don't fail the build;
// anything new does. `./gradlew detekt` checks, `./gradlew detektBaseline` re-records the baseline.
detekt {
    source.setFrom(
        fileTree(projectDir) {
            include("komelia-app/**/src/**/*.kt", "komelia-domain/**/src/**/*.kt", "komelia-infra/**/src/**/*.kt")
            include("komelia-ui/src/**/*.kt", "komelia-komf-extension/**/src/**/*.kt")
            exclude("**/build/**", "**/node_modules/**")
        }
    )
    config.setFrom(file("config/detekt/detekt.yml"))
    buildUponDefaultConfig = true
    baseline = file("config/detekt/baseline.xml")
    parallel = true
}

// fork: tests write their temporary folders inside the module's own build folder, emptied at the start of each
// run, not the system temp folder. Test databases stay open until the test JVM exits, so on Windows the tests can't
// delete their folders; in the system temp folder (on C:) about 10,000 of them piled up, 20 GB.
// fork: Android lint for every library module that has it (com.android.lint; the app module's own lint runs with
// its build). An error stops the task; rules switched off, and why, are in the module's lint.xml. CI runs this.
val libraryLint = tasks.register("libraryLint") {
    group = "verification"
    description = "Runs Android lint on the library modules"
}

subprojects {
    plugins.withId("com.android.lint") {
        libraryLint.configure { dependsOn(tasks.named("lint")) }
    }
    tasks.withType<Test>().configureEach {
        // fork: test classes run side by side in several JVMs (each test makes its own folders and fake servers);
        // -Pkomalilly.testForks=N sets how many, 1 runs them one after another as before
        maxParallelForks = providers.gradleProperty("komalilly.testForks").orNull?.toIntOrNull()
            ?: (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 8)
        // -Pkomalilly.testTemp=FOLDER puts those folders there, each module's in its own: the CI has one in memory, as the
        // databases of the tests wait for the disk at every change
        val testTemp = providers.gradleProperty("komalilly.testTemp").orNull?.let { File(it, path.replace(':', '_')) }
            ?: layout.buildDirectory.dir("test-temp").get().asFile
        systemProperty("java.io.tmpdir", testTemp.absolutePath)
        doFirst {
            testTemp.deleteRecursively()
            testTemp.mkdirs()
        }
    }
}

val linuxBuildDir = "$projectDir/cmake/build"
val windowsBuildDir = "$projectDir/cmake/build-w64"
val androidArm64BuildDir = "$projectDir/cmake/build-android-aarch64"
val androidArmv7aBuildDir = "$projectDir/cmake/build-android-armv7a"
val androidx8664BuildDir = "$projectDir/cmake/build-android-x86_64"
val androidx86BuildDir = "$projectDir/cmake/build-android-x86"

val resourcesDir = "$projectDir/komelia-infra/jni/src/jvmMain/resources/"
val androidJniLibsDir = "$projectDir/komelia-infra/jni/src/androidMain/jniLibs"
val composeDistroResourcesDir = "$projectDir/komelia-app/desktopApp/desktopUnpackedResources"
val composeCommonResources = "$projectDir/komelia-ui/src/commonMain/composeResources/files"

val epubReader = "$rootDir/komelia-epub-reader"
val epubReaderKomga = "$epubReader/komga-webui"
val epubReaderTtsu = "$epubReader/ttu-ebook-reader"

val linuxCommonLibs = setOf(
    "libintl.so",
    "libbrotlicommon.so",
    "libbrotlidec.so",
    "libbrotlienc.so",
    "libde265.so",
    "libdav1d.so",
    "libexif.so",
    "libexpat.so",
    "libffi.so",
    "libgio-2.0.so",
    "libglib-2.0.so",
    "libgmodule-2.0.so",
    "libgobject-2.0.so",
    "libheif.so",
    "libhwy.so",
    "liblcms2.so",
    "libjpeg.so",
    "libjxl.so",
    "libjxl_cms.so",
    "libjxl_threads.so",
    "libsharpyuv.so",
    "libpng.so",
    "libtiff.so",
    "libturbojpeg.so",
    "libvips.so",
    "libwebp.so",
    "libwebpdecoder.so",
    "libwebpdemux.so",
    "libwebpmux.so",
    "libz.so",
    "libkomelia_vips.so",
    "libkomelia_rar.so",
    "libkomelia_onnxruntime.so",
)
val androidLibs = linuxCommonLibs + setOf(
    "libkomelia_android_bitmap.so",
    "libiconv.so",
    "libomp.so",
    "libonnxruntime.so",
    "libonnxruntime_providers_shared.so",
)
val desktopLinuxLibs = linuxCommonLibs + setOf(
    "libkomelia_onnxruntime.so",
    "libkomelia_enumerate_devices_cuda.so",
    "libkomelia_enumerate_devices_rocm.so",
    "libkomelia_enumerate_devices_vulkan.so",
    "libkomelia_webview.so",
    "libkomelia_webkit_extension.so",
)
val desktopJniLibs = setOf(
    "libkomelia_vips.so",
    "libkomelia_rar.so",
    "libkomelia_onnxruntime.so",
    "libkomelia_enumerate_devices_cuda.so",
    "libkomelia_enumerate_devices_rocm.so",
    "libkomelia_enumerate_devices_vulkan.so",
    "libkomelia_skia.so",
    "libkomelia_webview.so",
    "libkomelia_webkit_extension.so",
)

val windowsLibs = setOf(
    "libbrotlicommon.dll",
    "libbrotlidec.dll",
    "libbrotlienc.dll",
    "libde265.dll",
    "libdav1d.dll",
    "libexif-12.dll",
    "libexpat-1.dll",
    "libffi-8.dll",
    "libgio-2.0-0.dll",
    "libglib-2.0-0.dll",
    "libgmodule-2.0-0.dll",
    "libgobject-2.0-0.dll",
    "libheif.dll",
    "libhwy.dll",
    "liblcms2.dll",
    "libintl-8.dll",
    "libjpeg-62.dll",
    "libjxl.dll",
    "libjxl_cms.dll",
    "libjxl_threads.dll",
    "libsharpyuv.dll",
    "libpng16.dll",
    "libtiff-6.dll",
    "libvips-42.dll",
    "libwebp.dll",
    "libwebpdecoder.dll",
    "libwebpdemux.dll",
    "libwebpmux.dll",
    "libz1.dll",
    "libstdc++-6.dll",
    "libwinpthread-1.dll",
    "libgcc_s_seh-1.dll",
    "libgomp-1.dll",
    "libkomelia_vips.dll",
    "komelia_rar.dll",
    "libkomelia_onnxruntime.dll",
    "libkomelia_onnxruntime_dml.dll",
    "libkomelia_enumerate_devices_dxgi.dll",
    "libkomelia_enumerate_devices_cuda.dll",
    "libkomelia_webview.dll",
)

interface Injected {
    @get:Inject
    val objectFactory: ObjectFactory

    @get:Inject
    val fs: FileSystemOperations
}

tasks.register<Sync>("linux-x86_64_copyJniLibs") {
    group = "komelia-build"
    from("$linuxBuildDir/sysroot/lib/")
    into(resourcesDir)
    val dependencies = desktopLinuxLibs
    include { it.name in dependencies }
}


tasks.register<Sync>("android-aarch64_copyJniLibs") {
    group = "komelia-build"
    dependsOn(":komelia-infra:database:sqlite:android-arm64-ExtractSqliteLib")

    from("$androidArm64BuildDir/sysroot/lib/")
    into("$androidJniLibsDir/arm64-v8a/")
    val dependencies = androidLibs
    include { it.name in dependencies }
}

tasks.register<Sync>("android-arm64_copyJniLibs") {
    group = "komelia-build"
    dependsOn(":komelia-infra:database:sqlite:android-arm64-ExtractSqliteLib")

    from("$androidArm64BuildDir/sysroot/lib/")
    into("$androidJniLibsDir/arm64-v8a/")
    val dependencies = androidLibs
    include { it.name in dependencies }
}

tasks.register<Sync>("android-armv7a_copyJniLibs") {
    group = "komelia-build"
    dependsOn(":komelia-infra:database:sqlite:android-armv7a-ExtractSqliteLib")

    from("$androidArmv7aBuildDir/sysroot/lib/")
    into("$androidJniLibsDir/armeabi-v7a/")
    val dependencies = androidLibs
    include { it.name in dependencies }
}

tasks.register<Sync>("android-x86_64_copyJniLibs") {
    group = "komelia-build"
    dependsOn(":komelia-infra:database:sqlite:android-x86_64-ExtractSqliteLib")
    from("$androidx8664BuildDir/sysroot/lib/")
    into("$androidJniLibsDir/x86_64/")
    val dependencies = androidLibs
    include { it.name in dependencies }
}

tasks.register<Sync>("android-x86_copyJniLibs") {
    group = "komelia-build"
    dependsOn(":komelia-infra:database:sqlite:android-x86-ExtractSqliteLib")
    from("$androidx86BuildDir/sysroot/lib/")
    into("$androidJniLibsDir/x86/")
    val dependencies = androidLibs
    include { it.name in dependencies }
}

tasks.register<Delete>("cleanJni") {
    group = "komelia-build"
    delete(linuxBuildDir)
    delete(windowsBuildDir)
    delete(fileTree(resourcesDir))
}

tasks.register<Sync>("windows-x86_64_copyJniLibs") {
    group = "komelia-build"

    duplicatesStrategy = EXCLUDE
    from("$windowsBuildDir/sysroot/bin/")
    into(resourcesDir)
    val dependencies = windowsLibs // fork: a local copy, which the configuration cache can store
    include { it.name in dependencies }

    // include mingw dlls if compiled using system toolchain
    from("/usr/x86_64-w64-mingw32/bin/")
    include("libstdc++-6.dll")
    include("libwinpthread-1.dll")
    include("libgcc_s_seh-1.dll")
    include("libgomp-1.dll")
    into(resourcesDir)
}

tasks.register<Sync>("windows-x86_64_copyJniLibsComposeResources") {
    group = "komelia-build"

    duplicatesStrategy = EXCLUDE
    from("$windowsBuildDir/sysroot/bin/")
    into("$composeDistroResourcesDir/windows")
    val dependencies = windowsLibs
    include { it.name in dependencies }

    // include mingw dlls if compiled using system toolchain
    from("/usr/x86_64-w64-mingw32/bin/")
    include("libstdc++-6.dll")
    include("libwinpthread-1.dll")
    include("libgcc_s_seh-1.dll")
    include("libgomp-1.dll")
    into("$composeDistroResourcesDir/windows")
}


tasks.register<Exec>("komgaNpmInstall") {
    group = "komelia-build"
    workingDir(epubReaderKomga)
    inputs.file("$epubReaderKomga/package.json")
    outputs.dir("$epubReaderKomga/node_modules")
    environment("NPM_CONFIG_ALLOW_GIT", "all")
    commandLine(
        if (Os.isFamily(Os.FAMILY_WINDOWS)) {
            "npm.cmd"
        } else {
            "npm"
        },
        "install",
    )
}

tasks.register<Exec>("komgaNpmBuild") {
    group = "komelia-build"
    dependsOn("komgaNpmInstall")
    workingDir(epubReaderKomga)
    inputs.dir(epubReaderKomga)
    inputs.dir("$epubReader/shared") // fork: in both
    outputs.dir("$epubReaderKomga/dist")
    commandLine(
        if (Os.isFamily(Os.FAMILY_WINDOWS)) {
            "npm.cmd"
        } else {
            "npm"
        },
        "run",
        "build",
    )
}

tasks.register<Exec>("ttsuNpmInstall") {
    group = "komelia-build"
    workingDir(epubReaderTtsu)
    inputs.file("$epubReaderTtsu/package.json")
    outputs.dir("$epubReaderTtsu/node_modules")
    commandLine(
        if (Os.isFamily(Os.FAMILY_WINDOWS)) {
            "npm.cmd"
        } else {
            "npm"
        },
        "install",
    )
}

tasks.register<Exec>("ttsuNpmBuild") {
    group = "komelia-build"
    dependsOn("ttsuNpmInstall")
    workingDir(epubReaderTtsu)
    inputs.dir(epubReaderTtsu)
    inputs.dir("$epubReader/shared") // fork: in both
    outputs.dir("$epubReaderTtsu/dist")
    commandLine(
        if (Os.isFamily(Os.FAMILY_WINDOWS)) {
            "npm.cmd"
        } else {
            "npm"
        },
        "run",
        "build",
    )
}

tasks.register<Sync>("buildEpubReaders") {
    group = "komelia-build"
    dependsOn("komgaNpmBuild")
    dependsOn("ttsuNpmBuild")

    from("$epubReaderKomga/dist/")
    from("$epubReaderTtsu/dist/")
    into(composeCommonResources)
    // fork: Sync mirrors the bundles into the resources folder; it owns only the reader files (the bundles and
    // their licence lists), everything else there (app licence, font licences, library list) is kept
    preserve {
        include("**")
        exclude("*.html", "*-licenses.json")
    }
}

tasks.register<Exec>("cmakeSystemDepsConfigure") {
    group = "komelia-build"
    delete("$projectDir/cmake-build")
    inputs.file("$projectDir/komelia-infra/image-decoder/vips/native/CMakeLists.txt")
    inputs.file("$projectDir/komelia-infra/webview/native/CMakeLists.txt")
    commandLine(
        "cmake",
        "-B", "cmake-build",
        "-G", "Ninja",
        "-DCMAKE_BUILD_TYPE=Release",
        "-DKOMELIA_SUPERBUILD=OFF"
    )
}

tasks.register<Exec>("cmakeSystemDepsBuild") {
    group = "komelia-build"
    dependsOn("cmakeSystemDepsConfigure")
    inputs.dir("$projectDir/cmake-build")
    outputs.dir("$projectDir/cmake-build/komelia-infra/image-decoder/native")
    outputs.dir("$projectDir/cmake-build/komelia-infra/webview/native")
    commandLine(
        "cmake",
        "--build",
        "cmake-build",
        "--parallel"
    )
}

tasks.register<Sync>("cmakeSystemDepsCopyJniLibs") {
    group = "komelia-build"
    dependsOn("cmakeSystemDepsBuild")
    inputs.dir("$projectDir/cmake-build/komelia-infra/webview/native")
    inputs.dir("$projectDir/cmake-build/komelia-infra/image-decoder/vips/native")
    inputs.dir("$projectDir/cmake-build/komelia-infra/rar/native")
    inputs.dir("$projectDir/cmake-build/komelia-infra/onnxruntime/native")
    outputs.dir(resourcesDir)

    from(
        "$projectDir/cmake-build/komelia-infra/image-decoder/vips/native",
        "$projectDir/cmake-build/komelia-infra/rar/native",
        "$projectDir/cmake-build/komelia-infra/webview/native",
        "$projectDir/cmake-build/komelia-infra/onnxruntime/native"
    )
    into(resourcesDir)
    val dependencies = desktopJniLibs
    include { it.name in dependencies }
}

tasks.register("komeliaBuildNonJvmDependencies") {
    group = "komelia-build"
    dependsOn("buildEpubReaders")
    dependsOn("cmakeSystemDepsCopyJniLibs")
}

tasks.register("desktopRun") {
    description = "run desktop app"
    group = "komelia-package"
    dependsOn(projects.komeliaApp.desktopApp.path + ":run")
}

tasks.register("desktopJar") {
    description = "create release jar for current OS"
    group = "komelia-package"
    dependsOn(projects.komeliaApp.desktopApp.path + ":packageReleaseUberJarForCurrentOS")
}

tasks.register("desktopDeb") {
    description = "create linux deb package"
    group = "komelia-package"
    dependsOn(projects.komeliaApp.desktopApp.path + ":packageReleaseDeb")
}

tasks.register("desktopMsi") {
    description = "create windows msi installer"
    group = "komelia-package"
    dependsOn(projects.komeliaApp.desktopApp.path + ":packageReleaseMsi")
}

tasks.register("androidDebug") {
    description = "build debug apk"
    group = "komelia-package"
    dependsOn(projects.komeliaApp.androidApp.path + ":assembleDebug")
}

tasks.register("androidRelease") {
    description = "build release apk"
    group = "komelia-package"
    dependsOn(projects.komeliaApp.androidApp.path + ":assembleRelease")
}

tasks.register("komfExtensionChrome") {
    description = "build komf extension for chrome"
    group = "komelia-package"
    dependsOn(projects.komeliaKomfExtension.app.path + ":packageExtension_prod_chrome")
}

tasks.register("komfExtensionFirefox") {
    description = "build komf extension for firefox"
    group = "komelia-package"
    dependsOn(projects.komeliaKomfExtension.app.path + ":packageExtension_prod_firefox")
}

tasks.register<DefaultTask>("komfWebUI") {
    description = "build and package webapp"
    group = "komelia-package"
    dependsOn(projects.komeliaApp.webApp.path + ":wasmJsBrowserDistribution")
    dependsOn(projects.komeliaInfra.imageDecoder.wasmImageWorker.path + ":wasmJsBrowserDistribution")

    val appInput = "${project.layout.projectDirectory}/komelia-app/webApp/build/dist/wasmJs/productionExecutable/"
    val appResourcesInput =
        "${project.layout.projectDirectory}/komelia-app/webApp/build/dist/wasmJs/productionExecutable/composeResources/io.github.snd_r.komelia.ui.komelia_ui.generated.resources/"
    val webWorkerInput =
        "${project.layout.projectDirectory}/komelia-infra/image-decoder/wasm-image-worker/build/dist/wasmJs/productionExecutable/"

    val output = "${project.layout.buildDirectory.get()}/komf-webui"
    val outputResourcesFiles =
        "${project.layout.buildDirectory.get()}/komf-webui/composeResources/io.github.snd_r.komelia.ui.komelia_ui.generated.resources/files"
    val outputResourcesValues =
        "${project.layout.buildDirectory.get()}/komf-webui/composeResources/io.github.snd_r.komelia.ui.komelia_ui.generated.resources/values"
    val outputResourcesDrawables =
        "${project.layout.buildDirectory.get()}/komf-webui/composeResources/io.github.snd_r.komelia.ui.komelia_ui.generated.resources/drawable"
    delete(output)
    mkdir(output)
    mkdir(outputResourcesFiles)
    mkdir(outputResourcesValues)
    mkdir(outputResourcesDrawables)
    inputs.dir(appInput)
    inputs.dir(appResourcesInput)
    inputs.dir(webWorkerInput)
    outputs.dir(output)
    outputs.dir(outputResourcesFiles)
    outputs.dir(outputResourcesValues)
    outputs.dir(outputResourcesDrawables)
    val injected = project.objects.newInstance<Injected>()

    doLast {
        fun gzipFiles(files: FileCollection, outputDir: String) {
            files.forEach { file ->
                val input = file.inputStream()
                val output = FileOutputStream("$outputDir/${file.name}.gz")
                val gzip = GZIPOutputStream(output)
                IOUtils.copyLarge(input, gzip)
                gzip.close()
                output.close()
                input.close()
            }
        }

        gzipFiles(
            injected.objectFactory.fileTree().from(appInput).matching {
                include("*.wasm")
                include("*.js")
                include("*.css")
            },
            output
        )
        injected.fs.copy {
            from(appInput)
            into(output)
            include("index.html")
        }
        gzipFiles(
            injected.objectFactory.fileTree().from(webWorkerInput).matching {
                include("*.wasm")
                include("*.js")
            },
            output
        )

        gzipFiles(
            injected.objectFactory.fileTree().from("$appResourcesInput/files").matching {
                include("*.html")
            },
            "$output/composeResources/io.github.snd_r.komelia.ui.komelia_ui.generated.resources/files"
        )
        gzipFiles(
            injected.objectFactory.fileTree().from("$appResourcesInput/values").matching {
                include("*.cvr")
            },
            "$output/composeResources/io.github.snd_r.komelia.ui.komelia_ui.generated.resources/values"
        )
        gzipFiles(
            injected.objectFactory.fileTree().from("$appResourcesInput/drawable"),
            "$output/composeResources/io.github.snd_r.komelia.ui.komelia_ui.generated.resources/drawable"
        )
    }
}
