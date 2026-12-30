plugins {
    alias(libs.plugins.android.library)

}

android {
    namespace = "com.harugon.ocapture.core.calibration"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 37
        consumerProguardFiles("consumer-rules.pro")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":core:model"))
    api(project(":core:vision"))
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}
