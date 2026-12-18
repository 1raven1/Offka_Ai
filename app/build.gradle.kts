plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    // Screenshot tests of the Compose UI on the JVM (no phone needed).
    alias(libs.plugins.roborazzi)
}

// Reference frames live outside the repository so they never end up in git.
val OFFKA_SCREENSHOT_DIR = "F:/Dewiar/Projects/AI/Ai_screenshots/roborazzi"

android {
    namespace = "com.dewiar.offkaai"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.dewiar.offkaai"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

        // Only 64-bit ARM: the future libMNN.so / libllm.so will be built for arm64-v8a.
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    // NDK pinned to the one installed in the local SDK (r28c) so Gradle never tries to download another.
    ndkVersion = "28.2.13676358"

    buildTypes {
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ""
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    // Model files must stay byte-exact on disk: compressed assets break mmap loading of .mnn weights.
    androidResources {
        noCompress += listOf("mnn", "weight", "txt", "json", "gguf", "safetensors", "bin")
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    // --- UI screenshot tests on the JVM (Robolectric Native Graphics + Roborazzi) ---
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all { test ->
                test.systemProperties["robolectric.pixelCopyRenderMode"] = "hardware"
                // Where the reference PNGs are written (read by ScreensVisualTest).
                test.systemProperties["offka.screenshot.dir"] = OFFKA_SCREENSHOT_DIR
                test.maxHeapSize = "2048m"
            }
        }
    }
}

roborazzi {
    outputDir.set(file(OFFKA_SCREENSHOT_DIR))
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)

    debugImplementation(libs.compose.ui.tooling)

    // --- Screenshot test stack (Robolectric + Roborazzi) ---
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.compose.ui.test.manifest)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.roborazzi.core)
    testImplementation(libs.roborazzi.junit.rule)
    testImplementation(libs.roborazzi.compose)
}
