plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.devtools.ksp)
}

android {
    namespace = "com.swift.browser.kiwiextension"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")
        val sdkRoot = System.getenv("ANDROID_SDK_ROOT")
            ?: System.getenv("ANDROID_HOME")
            ?: System.getProperty("android.sdk.path")
            ?: System.getenv("HOME")?.let { "$it/Android/Sdk" }
        val ndkMarker = sdkRoot?.let { file("$it/ndk/28.2.13676358/source.properties") }
        val hasNdk = file("src/main/cpp/CMakeLists.txt").exists() &&
            !System.getenv("NO_NDK").toBoolean() && ndkMarker?.exists() == true
        if (hasNdk) {
            externalNativeBuild {
                cmake {
                    cppFlags += listOf("-std=c++17", "-fexceptions", "-frtti")
                }
            }
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64") }
        }
    }

    val sdkRoot = System.getenv("ANDROID_SDK_ROOT")
        ?: System.getenv("ANDROID_HOME")
        ?: System.getProperty("android.sdk.path")
        ?: System.getenv("HOME")?.let { "$it/Android/Sdk" }
    val ndkMarker = sdkRoot?.let { file("$it/ndk/28.2.13676358/source.properties") }
    val hasNdk = file("src/main/cpp/CMakeLists.txt").exists() &&
        !System.getenv("NO_NDK").toBoolean() && ndkMarker?.exists() == true
    if (hasNdk) {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.22.1"
            }
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    // Dedicated V8 Worker Engine
    implementation(project(":extension-v8-runtime"))
    // Dedicated AdBlock Rust Engine
    implementation(project(":adblock-rust-engine"))
    // Browser Core & Feature Engines
    implementation(project(":desktop-engine"))
    implementation(project(":search-engine"))
    implementation(project(":developer-tools-engine"))
    implementation(project(":tab-engine"))
    implementation(project(":bookmark-engine"))
    implementation(project(":history-engine"))
    implementation(project(":cookie-engine"))
    implementation(project(":download-engine"))
    implementation(project(":notification-engine"))
    implementation(project(":permission-engine"))
    implementation(project(":security-engine"))
    implementation(project(":vpn-engine"))
    implementation(project(":database-core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)

    // Room & Moshi for full extension persistence and manifest parsing
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.moshi.kotlin)
    ksp(libs.moshi.kotlin.codegen)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
}
