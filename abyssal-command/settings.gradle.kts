pluginManagement {
    repositories {
        google()
        // Googles Spiegel zuerst: Maven Central drosselt CI-Rechner häufig.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Googles Spiegel zuerst: Maven Central drosselt CI-Rechner häufig.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "AbyssalCommand"
include(":app")
