import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Sternenreise: ruhiges Lernspiel zum Lesen und Rechnen. Es ist eine Seite aus dem Netzbau (lernspiel auf main), hier ganz ohne Netz. Nur für Handy, Tablet und Fold.
android {
    namespace = "app.meinplayer.sternenreise"
    compileSdk = 36

    defaultConfig { minSdk = 26 }
    // In der App liegen die Dateien aller Spiele beieinander; gleiche Namen überschrieben sich still.
    resourcePrefix = "reise"
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            // Damit prüft Gradle auch dann neu, wenn sich nur texte.js ändert.
            it.inputs.dir("src/test/seite")
            it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            it.systemProperty("bilder", "build/outputs/roborazzi")
            it.systemProperty("roborazzi.test.record", "true")
            it.systemProperty("robolectric.dependency.repo.id", "mirror")
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        }
    }
    lint { abortOnError = true }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    api(project(":spiele:gemeinsam"))

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
