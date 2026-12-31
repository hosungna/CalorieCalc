import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val signingPropertiesFile = rootProject.file("keystore.properties")
val signingProperties = Properties().apply { if (signingPropertiesFile.exists()) signingPropertiesFile.inputStream().use(::load) }

android {
    namespace = "com.hosungna.caloriecalc"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.hosungna.caloriecalc"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        ndk {
            // Phones ship arm64-v8a (+ 32-bit armeabi-v7a); dropping the x86/x86_64 emulator-only
            // ABIs keeps the app bundle small (17 MB instead of 36 MB).
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    bundle {
        // Keep BOTH values/ (English) and values-ko/ (Korean) in the base module on every
        // device: Play's default language split strips values-ko from English phones, which
        // would make the in-app KO | EN toggle impossible to switch.
        language {
            enableSplit = false
        }
    }

    signingConfigs {
        create("release") {
            if (signingPropertiesFile.exists()) {
                storeFile = rootProject.file(signingProperties.getProperty("storeFile"))
                storePassword = signingProperties.getProperty("storePassword")
                keyAlias = signingProperties.getProperty("keyAlias")
                keyPassword = signingProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            if (signingPropertiesFile.exists()) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core:1.7.6")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.google.android.gms:play-services-ads:23.6.0")

    // Free on-device scanning (bundled models — no API key, no per-call bill):
    //  - CameraX preview + capture
    //  - ML Kit Barcode Scanning (EAN/UPC/CODE-128) → Open Food Facts lookup
    //  - ML Kit Text Recognition (Latin) → Nutrition Facts label parser
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Guava supplies ListenableFuture, the return type of CameraX's ProcessCameraProvider.getInstance()
    // (already present transitively at runtime via the ads/ML Kit stack; declared here for compile visibility).
    implementation("com.google.guava:guava:31.1-android")

}
