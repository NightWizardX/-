pluginManagement {
    repositories {
        google()
        maven(providers.gradleProperty("mavenCentralMirror").get()) // see gradle.properties
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven(providers.gradleProperty("mavenCentralMirror").get()) // see gradle.properties
        mavenCentral()
        // Tesseract4Android (on-device OCR) is only published on JitPack. Nothing else may come
        // from there, and that library may come from nowhere else.
        exclusiveContent {
            forRepository { maven("https://jitpack.io") }
            filter { includeGroup("cz.adaptech.tesseract4android") }
        }
    }
}
rootProject.name = "ExpenseTracker"
include(":app")
