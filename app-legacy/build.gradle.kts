plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.kirdev.pulsedeckpanel.legacy"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.kirdev.pulsedeckpanel.legacy"
        minSdk = 19
        // Android 8+ devices use the main app (:app).
        maxSdk = 25
        targetSdk = 19
        versionCode = 4
        versionName = "1.0.7-legacy"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    // Last OkHttp line with Android 4.4 (API 19) support.
    implementation("com.squareup.okhttp3:okhttp:3.12.13")
    // Backports current TLS 1.2 cipher suites to old Android providers (including ARMv7/API 19).
    implementation("org.conscrypt:conscrypt-android:2.5.2")
}
