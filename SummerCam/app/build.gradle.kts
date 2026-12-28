plugins {
    id("com.android.application") // Kotlin zit ingebouwd sinds AGP 9
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "nl.summercam"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "nl.summercam"
        minSdk = 28 // Android 9, o.a. Galaxy S8
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"
        val siteUrl = (project.findProperty("siteUrl") as String?).orEmpty()
        buildConfigField("String", "SITE_URL", "\"$siteUrl\"")
    }

    // Vaste sleutel zodat updates over de oude app heen installeren.
    // Alleen voor eigen gebruik; maak een eigen geheime sleutel voor de Play Store.
    signingConfigs {
        create("sideload") {
            storeFile = rootProject.file("signing/sideload.keystore")
            storePassword = "summercam"
            keyAlias = "summercam"
            keyPassword = "summercam"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("sideload")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("com.google.zxing:core:3.5.3")
}
