plugins {
    id("com.android.test")
    id("androidx.baselineprofile")
}

android {
    namespace = "com.rostomusic.app.baselineprofile"
    compileSdk = 35

    defaultConfig {
        minSdk = 24
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The app this profile is generated for.
    targetProjectPath = ":app"
}

dependencies {
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    // Runs the generator below on a connected device or emulator.
    implementation("androidx.benchmark:benchmark-macro-junit4:1.3.0")
    implementation("androidx.test.ext:junit:1.2.1")
}
