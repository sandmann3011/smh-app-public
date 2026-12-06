pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    // PREFER_PROJECT: Das Kotlin-Plugin trägt für das Web-Ziel Download-Quellen (Node.js, Yarn) im Root-Projekt ein
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "SagsMitHonig"
include(":app")
include(":shared")
