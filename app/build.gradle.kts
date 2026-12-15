import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val sonaraVersionName = "0.1.0"
val sonaraVersionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1)

// Release signing: CI writes the release keystore from repo secrets
// (SONARA_KEYSTORE_B64 + SONARA_KEYSTORE_PASSWORD). Without them the build falls
// back to the committed development key, so every CI build still installs over the last one.
val releaseKeystoreFile = file("${rootDir}/release.jks")
val releaseKeystorePassword = System.getenv("SONARA_KEYSTORE_PASSWORD")?.trim()
val hasReleaseKey = releaseKeystoreFile.exists() && !releaseKeystorePassword.isNullOrEmpty()

android {
    namespace = "com.novasec.sonara"
    compileSdk = 35
    // On-device speech-to-text for auto lyrics (whisper.cpp) is native code.
    ndkVersion = "27.3.13750724"

    defaultConfig {
        applicationId = "com.novasec.sonara"
        minSdk = 24
        targetSdk = 35
        versionCode = sonaraVersionCode
        versionName = sonaraVersionName
        vectorDrawables.useSupportLibrary = true
        externalNativeBuild {
            cmake {
                arguments += listOf("-DCMAKE_BUILD_TYPE=Release", "-DANDROID_STL=c++_static")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.5"
        }
    }

    signingConfigs {
        create("dev") {
            storeFile = file("dev-signing/sonara-dev.jks")
            storePassword = "sonara-dev"
            keyAlias = "sonara-dev"
            keyPassword = "sonara-dev"
        }
        if (hasReleaseKey) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseKeystorePassword
                keyAlias = "sonara"
                keyPassword = releaseKeystorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("release") else signingConfigs.getByName("dev")
        }
        debug {
            signingConfig = signingConfigs.getByName("dev")
            applicationIdSuffix = ".debug"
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
        buildConfig = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "DebugProbesKt.bin")
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.04.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.9")
    implementation("androidx.datastore:datastore-preferences:1.1.4")
    implementation("androidx.palette:palette-ktx:1.0.0")

    val media3 = "1.6.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-common:$media3")
    // Some internet radio stations only stream as HLS playlists.
    implementation("androidx.media3:media3-exoplayer-hls:$media3")

    val room = "2.7.1"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.10.1")
    // Reads and writes tags in MP3, FLAC, Ogg, Opus, M4A and more (LGPL 2.1, used unmodified).
    implementation("net.jthink:jaudiotagger:3.0.1")

    // Frosted glass: real background blur on Android 12+, a soft tint below that.
    implementation("dev.chrisbanes.haze:haze:1.6.10")

    testImplementation("junit:junit:4.13.2")
    // Android ships org.json; plain JVM unit tests need a real copy to test the online parsers.
    testImplementation("org.json:json:20240303")
}
