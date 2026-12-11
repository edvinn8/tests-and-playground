plugins {
    id("com.android.application")
}

android {
    namespace = "io.github.edvinn8.carradio"
    // Glide 5 needs compileSdk 37+. This only affects compiling; minSdk decides which devices run it.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "io.github.edvinn8.carradio"
        // Media3 1.11 needs Android 6.0+. Head units with a current Chrome are newer than that.
        minSdk = 23
        targetSdk = 36
        versionCode = 4
        versionName = "0.4.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // POC: sign release with the debug key so the APK can be sideloaded as-is.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    val media3 = "1.11.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("com.github.bumptech.glide:glide:5.0.10")
}
