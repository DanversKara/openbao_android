plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.danverskara.baolock"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.danverskara.baolock"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    signingConfigs {
        create("release") {
            System.getenv("BAOLOCK_KEYSTORE")?.let { path ->
                storeFile = file(path)
                storePassword = System.getenv("BAOLOCK_KS_PASS")
                keyAlias = System.getenv("BAOLOCK_KEY_ALIAS")
                keyPassword = System.getenv("BAOLOCK_KEY_PASS")
            }
        }
    }

    buildTypes {
        release {
            // Release builds are NOT debuggable, so "adb run-as" cannot read app files.
            isDebuggable = false
            isMinifyEnabled = false
            if (System.getenv("BAOLOCK_KEYSTORE") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
                "META-INF/DEPENDENCIES",
            )
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Argon2id (memory-hard PIN key derivation)
    implementation("org.bouncycastle:bcprov-jdk18on:1.79")
}
