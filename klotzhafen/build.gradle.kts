import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Die Version steht im Dateinamen, damit man auf dem Gerät sieht, welche Probe man installiert.
base.archivesName.set("MeinPlayer-Klotzhafen-Probe-0.1")

android {
    namespace = "app.meinplayer.klotzhafen"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.meinplayer.klotzhafen"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
    }

    // Der Schlüssel liegt nicht im Repo. Ohne ihn wird mit dem lokalen Debug-Schlüssel signiert.
    val keystore = System.getenv("SIGNING_KEYSTORE_FILE")?.let(::file)?.takeIf { it.exists() }
    if (keystore != null) signingConfigs.create("personal") {
        storeFile = keystore
        storePassword = "meinplayer"
        keyAlias = "meinplayer"
        keyPassword = "meinplayer"
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("personal") ?: signingConfigs.getByName("debug")
            // Kein R8, wie in der App: Eine Probe soll das Spiel prüfen und nicht den Verkleinerer.
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    sourceSets["test"].java.srcDir("spiel/src/testFakes/java")
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            // Geprüft wird das Manifest, das wirklich ausgeliefert wird; in dem für Tests stehen fremde Einträge der Testwerkzeuge.
            it.dependsOn("processReleaseMainManifest")
            it.systemProperty("manifest", "build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml")
            it.systemProperty("bilder", "build/outputs/roborazzi")
            it.systemProperty("roborazzi.test.record", "true")
            it.systemProperty("robolectric.dependency.repo.id", "mirror")
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        }
    }
    lint { abortOnError = true; checkReleaseBuilds = false }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":klotzhafen:spiel"))
    implementation(libs.coroutines.android)
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
