pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        flatDir { dirs(rootDir.resolve("app/libs")) }
    }
}

rootProject.name = "VoiceInput"
include(":app")
