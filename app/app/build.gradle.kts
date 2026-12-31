import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secretProp(envKey: String, propKey: String): String =
    (System.getenv(envKey)?.takeIf { it.isNotBlank() } ?: localProps.getProperty(propKey) ?: "")
        .replace("\"", "")
        .trim()

android {
    namespace = "com.blood.tvlauncher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.callixtv.launcher"
        minSdk = 28
        targetSdk = 35
        versionCode = (project.findProperty("callixVersionCode")?.toString()?.toIntOrNull()) ?: 4
        versionName = (project.findProperty("callixVersionName")?.toString()) ?: "0.4.0"
        val traktClientId = secretProp("CALLIX_TRAKT_CLIENT_ID", "callix.trakt.clientId")
            .ifBlank { "x20u7Kb0-tCl1_qjeecAiqvnb0-5mtKKNdSyamBm7uc" }
        buildConfigField("String", "TRAKT_CLIENT_ID", "\"$traktClientId\"")
        buildConfigField("String", "TRAKT_REDIRECT_URI", "\"https://xolotlatoani.github.io/CallixTV/trakt-callback.html\"")
    }

    signingConfigs {
        create("release") {
            val ksPath = System.getenv("CALLIX_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("CALLIX_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("CALLIX_KEY_ALIAS") ?: "callixtv"
                keyPassword = System.getenv("CALLIX_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (!System.getenv("CALLIX_KEYSTORE_PATH").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.tvprovider:tvprovider:1.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Pure-JVM WebAssembly runtime to run Blood's 32-bit wasm32 engine on BOTH 32-bit & 64-bit TVs
    implementation("com.dylibso.chicory:runtime:1.7.5")
    implementation("com.dylibso.chicory:wasi:1.7.5")

    // Pure-Java QR code generator for zero-typing Phone Setup & OAuth approval
    implementation("com.google.zxing:core:3.5.3")

    // Native AndroidX Media3 ExoPlayer for in-launcher HLS (.m3u8) / IPTV live streaming
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
}
