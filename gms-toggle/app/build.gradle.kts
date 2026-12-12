plugins {
    id("com.android.application")
}

android {
    namespace = "io.github.edvinn8.gmstoggle"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "io.github.edvinn8.gmstoggle"
        // The head unit runs Android 7.1.2 (API 25).
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            // Small app, plain framework APIs: shrinking keeps the APK tiny for the head unit.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Signed like the car radio app: with the debug key (no key is committed).
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
