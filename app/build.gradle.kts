plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.schoolnet.diagnostics"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.schoolnet.diagnostics"
        minSdk = 26
        targetSdk = 35
        versionCode = 9
        versionName = "0.8.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
