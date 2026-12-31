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
// MeinPlayer Auto: Filme, Serien und Sender auf der Anzeige im geparkten Auto. Von der Haupt-App kennt es nur den Draht dazwischen.
include(":auto", ":draht")
// Die Spiele für Kinder. Gemeinsam ist ihnen nur der Rahmen; von MeinPlayer weiss keines etwas. Klotzhafen läuft auch allein, als Probe-App.
include(":spiele:gemeinsam", ":spiele:heldenkino", ":spiele:inselretter")
include(":spiele:sternenreise", ":spiele:wuerfelwelt")
include(":klotzhafen", ":klotzhafen:spiel")
