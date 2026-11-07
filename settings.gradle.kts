pluginManagement {
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "com.android.application" || requested.id.id == "com.android.library") {
                useModule("com.android.tools.build:gradle:${requested.version}")
            }
        }
    }
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "EnglishApp"
include(":app")
include(":feature-01-word-memory")
include(":feature-02-dictionary")
include(":study-contracts")
include(":feature-03-media")
include(":speech-runtime")
project(":speech-runtime").projectDir = file("experiments/tts-device-probe")
