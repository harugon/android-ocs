plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.harugon.ocapture"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.harugon.ocapture"
        minSdk = 37
        targetSdk = 37
        versionCode = 1
        versionName = "0.8.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // 自動アップデートの配信 Worker のベース URL（例: https://updates.example.com）。
        // 空のままなら updater は動かない。CI では環境変数 OCAPTURE_UPDATE_BASE_URL、手元では gradle プロパティで渡す。
        val updateBaseUrl = (providers.gradleProperty("ocapture.updateBaseUrl").orNull
            ?: providers.environmentVariable("OCAPTURE_UPDATE_BASE_URL").orNull ?: "").trim()
        require(updateBaseUrl.isEmpty() || updateBaseUrl.startsWith("https://")) { "update base URL must use https" }
        buildConfigField("String", "UPDATE_BASE_URL", "\"$updateBaseUrl\"")
        buildConfigField("String", "UPDATE_APP_ID", "\"ocapture\"")

        // クラッシュ・エラー報告（Sentry）の送信先。空のままなら何も送らない。
        // CI では環境変数 SENTRY_DSN（GitHub Secrets）、手元では gradle プロパティで渡す。
        manifestPlaceholders["sentryDsn"] = (providers.gradleProperty("ocapture.sentryDsn").orNull
            ?: providers.environmentVariable("SENTRY_DSN").orNull ?: "").trim()

        ndk {
            // 仕様書：ARM64
            abiFilters += "arm64-v8a"
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            manifestPlaceholders["sentryEnvironment"] = "debug"
        }
        release {
            manifestPlaceholders["sentryEnvironment"] = "production"
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:camera"))
    implementation(project(":core:vision"))
    implementation(project(":core:calibration"))
    implementation(project(":core:sensor"))
    implementation(project(":core:database"))
    implementation(project(":core:storage"))
    implementation(project(":core:designsystem"))
    implementation(project(":updater"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.exifinterface)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.sentry.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
