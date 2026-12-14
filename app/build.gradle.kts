plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ejemplo.controlbt"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ejemplo.controlbt"
        minSdk = 28          // Android 9: primera versión con el perfil "dispositivo HID"
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
