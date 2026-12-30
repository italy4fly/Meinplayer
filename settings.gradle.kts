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
        // Googles Spiegel zuerst: Maven Central weist GitHub-Rechner oft wegen Überlastung ab.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "MeinPlayer"
include(":core", ":app", ":pc")
// Kleine private Probe-App: Läuft ein Film auf der Anzeige im geparkten Auto? Sie hängt von keinem anderen Modul ab.
include(":autoprobe")
// Ein Bauspiel für Kinder: das Spiel selbst und die Probe-App, in der es allein läuft. Beide hängen von keinem anderen Modul ab.
include(":klotzhafen", ":klotzhafen:spiel")
