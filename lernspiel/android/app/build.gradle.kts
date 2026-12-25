import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Das Spiel selbst ist die Webseite ../index.html. Für die App wird sie kopiert und
// lädt ihre Schriften aus der App statt aus dem Internet: Die App hat keinen Netzzugriff.
val webAssets = layout.buildDirectory.dir("webAssets")
val copyGame by tasks.registering(Copy::class) {
    from(rootProject.file("../index.html"))
    into(webAssets)
    filter { line: String ->
        when {
            "fonts.googleapis.com/css2" in line -> """<link rel="stylesheet" href="fonts/fonts.css">"""
            "rel=\"preconnect\"" in line -> ""
            else -> line
        }
    }
    doLast {
        val html = webAssets.get().file("index.html").asFile.readText()
        check("fonts/fonts.css" in html && "fonts.googleapis.com" !in html) {
            "Die Schriften in index.html wurden nicht auf die App-Schriften umgestellt."
        }
    }
}

android {
    namespace = "app.sternenreise"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.sternenreise"
        minSdk = 26
        targetSdk = 36
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "1.0"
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
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { buildConfig = true }
    sourceSets["main"].assets.srcDir(webAssets)
    lint { abortOnError = true; checkReleaseBuilds = false }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

tasks.named("preBuild") { dependsOn(copyGame) }
