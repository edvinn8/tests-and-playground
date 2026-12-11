plugins {
    id("com.android.application")
}

android {
    namespace = "io.github.edvinn8.carradio"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.edvinn8.carradio"
        // Media3 1.11 needs Android 6.0+. Head units with a current Chrome are newer than that.
        minSdk = 23
        targetSdk = 36
        versionCode = 2
        versionName = "0.2.0"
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
}
