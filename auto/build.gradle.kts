import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Dieselbe Nummer wie die Haupt-App: Zusammen gebaut, passen sie auch zusammen.
val number = "4.9"

// Die Version steht im Dateinamen, damit man auf dem Handy sieht, was man installiert.
base.archivesName.set("MeinPlayer_Auto_v$number")

android {
    namespace = "app.meinplayer.auto"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.meinplayer.auto"
        minSdk = 35 // Android Auto zeigt solche Apps erst ab Android 15
        targetSdk = 36
        versionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()?.plus(100) ?: 22) + 23 // wie in :app
        versionName = number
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
            // Kein R8, wie in der App: Zuverlässigkeit zählt mehr als Grösse.
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    // Die erfundene Haupt-App; dazu Testfilm und ein Stück Sender.
    sourceSets["test"].java.srcDir("../draht/src/testFakes/java")
    sourceSets["test"].resources.srcDirs("../draht/src/testFakes/resources", "../core/src/test/resources")
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            // Jede Testklasse bekommt ihren eigenen Prozess: Reste des laufenden Bildes aus einem Test hielten sonst manchmal die Anzeigen-Meldungen eines anderen auf.
            it.forkEvery = 1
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
    implementation(project(":draht"))
    implementation(libs.coroutines.android)
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.hls)
    implementation(libs.media3.ui)
    implementation(libs.media3.ffmpeg)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
