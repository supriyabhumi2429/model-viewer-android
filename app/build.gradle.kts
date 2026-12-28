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
        versionCode = 2
        versionName = "1.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Real phones only: drop x86/x86_64 (emulator) native libraries to roughly halve the APK.
        ndk {
            abiFilters.addAll(listOf("armeabi-v7a", "arm64-v8a"))
        }
    }

    buildTypes {
        release {
            // R8 package-scoped optimization made a kotlin-stdlib class inaccessible at runtime
            // (IllegalAccessError, release builds only), so it is disabled.
            optimization {
                enable = false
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