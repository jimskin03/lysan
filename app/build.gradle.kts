import com.android.build.api.variant.ApplicationVariant

plugins {
    id("com.android.application")
    kotlin("plugin.serialization") version "2.4.0"
    kotlin("plugin.compose") version "2.4.0"
}

android {
    compileSdk = 37
    testBuildType = "runTests"

    val requestedAbis = (project.findProperty("abis") as String?)
        ?.split(",")
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?: listOf("arm64-v8a")

    defaultConfig {
        applicationId = "org.lysan.keyboard"
        minSdk = 21
        targetSdk = 37
        versionCode = 100
        versionName = "0.1.0"
        ndk {
            abiFilters.clear()
            abiFilters.addAll(requestedAbis)
        }
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }

    androidResources {
        noCompress += listOf("gz", "tzf", "onnx", "tpar", "wav", "dict")
    }

    signingConfigs {
        create("releaseConfig") {
            val storeFilePath = System.getenv("SIGNING_STORE_FILE")
            if (!storeFilePath.isNullOrBlank() && file(storeFilePath).exists()) {
                storeFile = file(storeFilePath)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = false
            isDebuggable = false
            isJniDebuggable = false
            val releaseConfig = signingConfigs.getByName("releaseConfig")
            signingConfig = if (releaseConfig.storeFile != null) releaseConfig else signingConfigs.getByName("debug")
        }
        create("nouserlib") { // same as release, but does not allow the user to provide a library
            isMinifyEnabled = true
            isShrinkResources = false
            isDebuggable = false
            isJniDebuggable = false
        }
        debug {
            // "normal" debug has minify for smaller APK and better performance
            isMinifyEnabled = true
            isJniDebuggable = false
            applicationIdSuffix = ".debug"
        }
        create("runTests") { // build variant for running tests on CI that skips tests known to fail
            isMinifyEnabled = false
            isJniDebuggable = false
        }
        create("debugNoMinify") { // for faster builds in IDE
            isDebuggable = true
            isMinifyEnabled = false
            isJniDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".debug"
            //isDefault = true // would be nice as default, but breaks unit test handling in Android Studio
        }

        androidComponents.onVariants { variant: ApplicationVariant ->
            if (variant.buildType == "debug") {
                variant.proguardFiles = emptyList()
                //noinspection ProguardAndroidTxtUsage we intentionally use the "normal" file here
                variant.proguardFiles.add(project.layout.buildDirectory.file(project.buildFile.parent + "/dontoptimize.pro"))
                variant.proguardFiles.add(project.layout.buildDirectory.file(project.buildFile.parent + "/proguard-rules.pro"))
            }
            variant.outputs.forEach { output ->
                if (output is com.android.build.api.variant.impl.VariantOutputImpl) {
                    output.outputFileName = "Lysan_${defaultConfig.versionName}-${variant.buildType}.apk"
                }
            }
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
        compose = true
    }

    externalNativeBuild {
        ndkBuild {
            path = File("src/main/jni/Android.mk")
        }
    }
    ndkVersion = "28.0.13004108"

    packaging {
        jniLibs {
            // Required for Android 15+ / Google Play 16 KB page-size alignment and direct mmap loading (faster cold start, no disk extraction)
            useLegacyPackaging = false
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // see https://github.com/HeliBorg/HeliBoard/issues/477
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    namespace = "helium314.keyboard.latin"
    lint {
        abortOnError = true
    }
}

dependencies {
    // androidx
    implementation("androidx.core:core-ktx:1.17.0") // 1.18.0 requires minSdk 23
    implementation("androidx.fragment:fragment:1.8.6") // satisfies InvalidFragmentVersionForActivityResult lint check
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.autofill:autofill:1.3.0")
    implementation("androidx.viewpager2:viewpager2:1.1.0")

    // kotlin
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")

    // compose
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation(platform("androidx.compose:compose-bom:2025.11.01")) // newer requires minSdk 23
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    "debugNoMinifyImplementation"("androidx.compose.ui:ui-tooling")
    implementation("androidx.navigation:navigation-compose:2.9.8")
    implementation("sh.calvin.reorderable:reorderable:3.1.0") // for easier re-ordering
    implementation("com.github.skydoves:colorpicker-compose:1.1.3") // for user-defined colors, newer requires minSdk 23

    // test
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit")
    testImplementation("org.mockito:mockito-core:5.23.0")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.test:runner:1.7.0")
    testImplementation("androidx.test:core:1.7.0")
}

// ---------- TinyASR Rust + Host JNI build integration ----------
val tinyAsrDirPath: String = rootProject.file("native/tinyasr").absolutePath
val jniCFilePath: String = file("src/main/jni/tinyasr_jni.c").absolutePath
val ndkVersionStr: String = android.ndkVersion
val sdkDirPath: String = run {
    val localPropsFile = rootProject.file("local.properties")
    val fromProps = if (localPropsFile.isFile) {
        localPropsFile.readLines()
            .firstOrNull { it.trimStart().startsWith("sdk.dir=") }
            ?.substringAfter("sdk.dir=")
            ?.trim()
            ?.replace("\\\\", "\\")
            ?.replace("\\:", ":")
    } else null
    fromProps
        ?: System.getenv("ANDROID_HOME")
        ?: System.getenv("ANDROID_SDK_ROOT")
        ?: File(System.getProperty("user.home"), "Android/Sdk").absolutePath
}
val ndkDirPath: String = File(sdkDirPath, "ndk/$ndkVersionStr").absolutePath
val cargoExe: String = listOf(
    File(System.getProperty("user.home"), ".cargo/bin/cargo"),
    File("/usr/local/bin/cargo"),
    File("/usr/bin/cargo"),
).firstOrNull { it.isFile && it.canExecute() }?.absolutePath ?: "cargo"

val requestedAbisForRust: List<String> = (project.findProperty("abis") as String?)
    ?.split(",")
    ?.map { it.trim() }
    ?.filter { it.isNotEmpty() }
    ?: listOf("arm64-v8a")

val cargoBuildTinyAsr = tasks.register("cargoBuildTinyAsr") {
    group = "build"
    description = "Builds dkaraush/tinyasr Rust static library for requested Android ABIs"
    inputs.dir(File(tinyAsrDirPath, "src"))
    inputs.dir(File(tinyAsrDirPath, "include"))
    inputs.file(File(tinyAsrDirPath, "Cargo.toml"))
    val dirPath = tinyAsrDirPath
    val ndkPath = ndkDirPath
    val cargoBin = cargoExe
    val abis = requestedAbisForRust
    val userHome = System.getProperty("user.home")
    doLast {
        val llvmBin = File(ndkPath, "toolchains/llvm/prebuilt/linux-x86_64/bin")
        val arPath = File(llvmBin, "llvm-ar").absolutePath

        for (abi in abis) {
            val (rustTarget, clangName, envSuffix) = when (abi) {
                "arm64-v8a" -> Triple("aarch64-linux-android", "aarch64-linux-android21-clang", "AARCH64_LINUX_ANDROID")
                "x86_64" -> Triple("x86_64-linux-android", "x86_64-linux-android21-clang", "X86_64_LINUX_ANDROID")
                else -> continue
            }
            val clangPath = File(llvmBin, clangName).absolutePath
            val outLib = File(dirPath, "target/$rustTarget/release/libtinyasr.a")
            val process = ProcessBuilder(cargoBin, "build", "--release", "--features", "c-api", "--target", rustTarget)
                .directory(File(dirPath))
                .inheritIO()
                .apply {
                    val env = environment()
                    env["CARGO_TARGET_${envSuffix}_LINKER"] = clangPath
                    env["CC_${rustTarget.replace('-', '_')}"] = clangPath
                    env["AR_${rustTarget.replace('-', '_')}"] = arPath
                    env["PATH"] = "$userHome/.cargo/bin:${env["PATH"] ?: ""}"
                }
                .start()
            val exitCode = process.waitFor()
            if (exitCode != 0 || !outLib.isFile) {
                throw GradleException("cargo build failed for $rustTarget (exit=$exitCode, lib=$outLib)")
            }
        }
    }
}

tasks.configureEach {
    if (name == "preBuild" || name.startsWith("configureNdkBuild") || name.startsWith("buildNdkBuild")) {
        dependsOn(cargoBuildTinyAsr)
    }
}

val hostJniOutDir = layout.buildDirectory.dir("host-jni")
val hostJniOutDirPath: String = hostJniOutDir.get().asFile.absolutePath
val buildHostTinyAsrJni = tasks.register("buildHostTinyAsrJni") {
    group = "verification"
    description = "Builds TinyASR Rust static library and JNI bridge for host Linux unit tests"
    inputs.dir(File(tinyAsrDirPath, "src"))
    inputs.dir(File(tinyAsrDirPath, "include"))
    inputs.file(File(tinyAsrDirPath, "Cargo.toml"))
    inputs.file(File(jniCFilePath))
    outputs.dir(hostJniOutDir)
    val dirPath = tinyAsrDirPath
    val jniC = jniCFilePath
    val outDirPath = hostJniOutDirPath
    val cargoBin = cargoExe
    val userHome = System.getProperty("user.home")
    doLast {
        val osName = System.getProperty("os.name").lowercase()
        if (!osName.contains("linux")) {
            logger.lifecycle("Skipping host TinyASR JNI build on non-Linux OS: $osName")
            return@doLast
        }
        val cargoProc = ProcessBuilder(cargoBin, "build", "--release", "--features", "c-api")
            .directory(File(dirPath))
            .inheritIO()
            .apply {
                val env = environment()
                env["PATH"] = "$userHome/.cargo/bin:${env["PATH"] ?: ""}"
            }
            .start()
        if (cargoProc.waitFor() != 0) {
            throw GradleException("Host cargo build failed for TinyASR")
        }

        val outDir = File(outDirPath)
        outDir.mkdirs()
        val javaHome = System.getenv("JAVA_HOME")?.takeIf { it.isNotBlank() }
            ?: System.getProperty("java.home")
        val outSo = File(outDir, "libtinyasr_jni.so")
        val libA = File(dirPath, "target/release/libtinyasr.a")
        val gccProc = ProcessBuilder(
            "gcc", "-shared", "-fPIC", "-O2",
            "-I$javaHome/include",
            "-I$javaHome/include/linux",
            "-I${File(dirPath, "include").absolutePath}",
            jniC,
            "-Wl,--whole-archive", libA.absolutePath, "-Wl,--no-whole-archive",
            "-lm", "-lpthread", "-ldl",
            "-o", outSo.absolutePath
        )
            .inheritIO()
            .start()
        if (gccProc.waitFor() != 0 || !outSo.isFile) {
            throw GradleException("Host gcc build failed for libtinyasr_jni.so")
        }
    }
}

val tinyAsrAssetsDirPath: String = file("src/main/assets/tinyasr").absolutePath
tasks.withType<Test>().configureEach {
    dependsOn(buildHostTinyAsrJni)
    systemProperty("java.library.path", hostJniOutDirPath)
    systemProperty("tinyasr.assets.dir", tinyAsrAssetsDirPath)
}
