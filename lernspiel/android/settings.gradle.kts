pluginManagement {
    repositories {
        google()
        // Googles Spiegel zuerst: Maven Central weist GitHub-Rechner oft wegen Überlastung ab.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "Sternenreise"
include(":app")
