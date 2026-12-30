pluginManagement {
    repositories {
        google()
        // Maven Central のレート制限（HTTP 429）対策として Google のミラーを優先する
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Maven Central のレート制限（HTTP 429）対策として Google のミラーを優先する
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}

rootProject.name = "ocapture-studio"

include(":app")
include(":core:model")
include(":core:camera")
include(":core:vision")
include(":core:calibration")
include(":core:sensor")
include(":core:database")
include(":core:storage")
include(":core:designsystem")
// 自動アップデート
include(":updater")
