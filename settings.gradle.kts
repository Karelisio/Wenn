// Appli native Wenn (Kotlin + Compose). L'ancien client Capacitor (android/)
// est un projet Gradle séparé, volontairement non inclus ici.
pluginManagement {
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

rootProject.name = "Wenn"
include(":app")
