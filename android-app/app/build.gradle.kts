plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.blood.tvlauncher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.callixtv.launcher"
        minSdk = 28
        targetSdk = 35
        versionCode = (project.findProperty("callixVersionCode")?.toString()?.toIntOrNull()) ?: 2
        versionName = (project.findProperty("callixVersionName")?.toString()) ?: "1.0.1"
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
}
