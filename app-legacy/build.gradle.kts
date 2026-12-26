import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// Release key: keystore.properties next to the project (never in git). Without it only debug builds.
val signing = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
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
        versionCode = 5
        versionName = "1.0.8-legacy"
    }

    signingConfigs {
        if (signing.containsKey("storeFile")) {
            create("release") {
                storeFile = rootProject.file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
        }
    }

    lint {
        // targetSdk 19 is intentional: this app is only for Android 4.4-7.1 and is not on Google Play.
        disable += "ExpiredTargetSdkVersion"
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
