plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.krish.assistant"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.krish.assistant"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1"
        buildConfigField("String", "PICOVOICE_KEY", "\"PUT_YOUR_ACCESS_KEY_HERE\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("ai.picovoice:porcupine-android:3.0.2")
}
