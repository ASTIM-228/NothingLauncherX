plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.nothinglauncherx"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.nothinglauncherx"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
    }
}
