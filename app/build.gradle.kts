plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.supriya.modelviewer"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.supriya.modelviewer"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)

    // Filament: 3D rendering + glb loading
    implementation("com.google.android.filament:filament-android:1.81.2")
    implementation("com.google.android.filament:gltfio-android:1.81.2")

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}