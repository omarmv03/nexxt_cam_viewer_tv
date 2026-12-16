plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "ar.camaras.tv"
    compileSdk = 34

    defaultConfig {
        applicationId = "ar.camaras.tv"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        val url = (project.findProperty("dashboardUrl") as String?) ?: ""
        buildConfigField("String", "DASHBOARD_URL", "\"$url\"")
    }

    buildFeatures { buildConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
