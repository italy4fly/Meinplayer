import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Seit 4.5 ist alles dabei. Zum Suchen eines Fehlers lässt sich jeder Teil einzeln weglassen: -Pspiele=false, -Psuche=false, -Pdownloads=false, -Pauto=false.
fun with(part: String) = providers.gradleProperty(part).orNull != "false"
val games = with("spiele")
// Ohne die neue Suche sucht die App wie in 4.0 und sammelt auch nichts.
val suche = with("suche")
// Ohne Downloads fehlen auch ihr Dienst und ihre Berechtigungen.
val downloads = with("downloads")
// Der Dienst für MeinPlayer Auto. Es gibt ihn nur auf dem Handy und dem Fold.
val auto = with("auto")

android {
    namespace = "app.meinplayer"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.meinplayer"
        minSdk = 26
        targetSdk = 36
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()?.plus(100) ?: 22
        versionName = "3.2"
        // V4: die App, wie sie seit 4.0 aussieht und bedient wird. HINGE: was nur ein Gerät mit Scharnier braucht (Milchglas beim Klappen, Aufstellen, Wechsel des Bildschirms).
        buildConfigField("boolean", "V4", "false")
        buildConfigField("boolean", "HINGE", "false")
        // „Spielen“ in Kinderprofilen.
        buildConfigField("boolean", "GAMES", "$games")
        buildConfigField("boolean", "DOWNLOADS", "false")
        buildConfigField("boolean", "SEARCH", "$suche")
    }

    // Vier Apps aus demselben Code: fürs Handy, für faltbare Handys, als Fernbedienung und für die Box am Fernseher.
    flavorDimensions += "app"
    productFlavors {
        create("handy") {
            isDefault = true
            // Über 32: Diese Nummer trug die Probe zu 4.2, die auf manchen Geräten liegt.
            versionCode = defaultConfig.versionCode!! + 22
            versionName = "4.8"
            buildConfigField("boolean", "DOWNLOADS", "$downloads")
            buildConfigField("boolean", "V4", "true")
            buildConfigField("boolean", "REMOTE", "false")
            buildConfigField("boolean", "TV", "false")
        }
        // Fürs Pixel Fold: dieselbe App wie auf dem Handy, sie lässt sich darum einfach darüber installieren.
        create("fold") {
            versionCode = defaultConfig.versionCode!! + 22
            versionName = "4.8 Fold"
            buildConfigField("boolean", "REMOTE", "false")
            buildConfigField("boolean", "TV", "false")
            buildConfigField("boolean", "V4", "true")
            buildConfigField("boolean", "HINGE", "true")
            buildConfigField("boolean", "DOWNLOADS", "$downloads")
        }
        create("fernbedienung") {
            applicationId = "app.meinplayer.fernbedienung"
            versionCode = defaultConfig.versionCode!! + 22
            versionName = "4.8"
            buildConfigField("boolean", "V4", "true")
            buildConfigField("boolean", "REMOTE", "true")
            buildConfigField("boolean", "GAMES", "false")
            buildConfigField("boolean", "SEARCH", "false")
            buildConfigField("boolean", "TV", "false")
        }
        // Für Google TV: eigene Oberfläche fürs Steuerkreuz in src/tv, Wiedergabe und Daten wie auf dem Handy.
        create("tv") {
            applicationId = "app.meinplayer.tv"
            versionCode = defaultConfig.versionCode!! + 22
            versionName = "4.8"
            buildConfigField("boolean", "REMOTE", "false")
            buildConfigField("boolean", "TV", "true")
        }
    }

    // Der Schlüssel liegt nicht im Repo. Ohne ihn wird mit dem lokalen Debug-Schlüssel signiert.
    val keystore = System.getenv("SIGNING_KEYSTORE_FILE")?.let(::file)?.takeIf { it.exists() }
    if (keystore != null) signingConfigs.create("personal") {
        storeFile = keystore
        storePassword = "meinplayer"
        keyAlias = "meinplayer"
        keyPassword = "meinplayer"
    }

    // Daten, Regeln und Seiten, die auch die PC-App benutzt.
    sourceSets["main"].java.srcDir("../gemeinsam")
    sourceSets["test"].java.srcDir("../gemeinsam-test")
    // Was seit 4.0 auf dem Handy und auf dem Fold gleich ist, prüfen dieselben Tests, jede App auf ihren eigenen Bildschirmgrössen (Sizes.kt).
    for (app in listOf("Handy", "Fold")) sourceSets["test$app"].java.srcDir("src/testV4/java")
    if (downloads) for (app in listOf("handy", "fold")) sourceSets[app].res.srcDir("src/downloads/res")
    // Das Genreverzeichnis für die Suche. Ohne die Datei darin sucht die App nur mit dem, was der Anbieter nennt.
    if (suche) for (app in listOf("handy", "fold", "tv")) sourceSets[app].assets.srcDir("src/verzeichnis/assets")
    if (auto) for (app in listOf("handy", "fold")) {
        sourceSets[app].java.srcDir("src/auto/java")
        sourceSets["test" + app.replaceFirstChar(Char::uppercase)].apply { java.srcDirs("src/testAuto/java", "../draht/src/testFakes/java"); resources.srcDir("../draht/src/testFakes/resources") }
        project.dependencies.add("${app}Implementation", project(":draht"))
    }

    // Die Spiele liegen für sich: nie in der Fernbedienung, und mit -Pspiele=false auch in keiner App, die ausgeliefert wird. Zum Prüfen sind sie immer dabei.
    for ((app, look) in listOf("handy" to "Touch", "fold" to "Touch", "tv" to "Tv")) {
        for (type in listOfNotNull("Debug", "Release".takeIf { games })) sourceSets.maybeCreate(app + type).apply {
            java.srcDirs("src/spielen/java", "src/spielen$look/java")
            res.srcDir("src/spielen/res")
            manifest.srcFile("src/spielen/AndroidManifest.xml")
            project.dependencies.add(implementationConfigurationName, project(":klotzhafen:spiel"))
            project.dependencies.add(implementationConfigurationName, project(":spiele:heldenkino"))
            project.dependencies.add(implementationConfigurationName, project(":spiele:inselretter"))
            project.dependencies.add(implementationConfigurationName, project(":spiele:wuerfelwelt"))
            // Die Sternenreise bedient man mit dem Finger; in der App für den Fernseher ist sie gar nicht enthalten.
            if (look == "Touch") project.dependencies.add(implementationConfigurationName, project(":spiele:sternenreise"))
        }
        sourceSets.maybeCreate("test${app.replaceFirstChar(Char::uppercase)}Debug").java.apply {
            srcDir(if (look == "Tv") "src/testSpielenTv/java" else "src/testSpielen/java")
            // Hier kommen alle Spiele zusammen, darum entsteht hier die gemeinsame Satzliste für die Erzählerin.
            if (look != "Tv") for (m in listOf("spiele/gemeinsam", "spiele/heldenkino", "spiele/inselretter", "spiele/wuerfelwelt", "klotzhafen/spiel")) srcDir(rootDir.resolve("$m/src/testTexte/java"))
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("personal") ?: signingConfigs.getByName("debug")
            // Kein R8: Die App wird direkt installiert, Größe ist zweitrangig, Zuverlässigkeit nicht.
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/OSGI-INF/MANIFEST.MF") }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            it.maxParallelForks = 3 // die Testklassen laufen nebeneinander
            it.maxHeapSize = "1g" // über 800 Tests mit Bildern: Die üblichen 512 MB reichen nicht immer
            it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL // ein seltener Fehler soll sich gleich beim ersten Mal erklären
            // Die übrigen Tests bedienen die Handy-Oberfläche, die es auf dem Fernseher nicht gibt.
            if ("Tv" in it.name) it.filter.includeTestsMatching("app.meinplayer.tv.*")
            // Die übrigen Tests bedienen das Handy. Für die Fernbedienung gelten ihre eigenen.
            if ("Fernbedienung" in it.name) { it.filter.includeTestsMatching("app.meinplayer.RemoteTest"); it.filter.includeTestsMatching("app.meinplayer.fern.*") }
            // Jede App legt ihre Bilder in einen eigenen Ordner, sonst überschrieben sie sich gegenseitig.
            it.systemProperty("bilder", "build/outputs/roborazzi" + (listOf("Fold", "Fernbedienung").firstOrNull { f -> f in it.name }?.let { f -> "/" + f.lowercase() } ?: ""))
            it.systemProperty("roborazzi.test.record", "true")
            // Entwurf fürs neue Aussehen: -Pentwurf=jetzt|blau|gold, siehe Theme.kt und EntwurfTest.
            providers.gradleProperty("entwurf").orNull?.let { e -> it.systemProperty("entwurf", e) }
            // Schreibt die Satzliste für die Erzählerin neu, statt sie nur zu prüfen, siehe werkzeug/stimme/README.md.
            if (providers.gradleProperty("saetze").isPresent) it.systemProperty("saetze", "neu")
            it.inputs.files(rootDir.resolve("werkzeug/stimme/saetze.txt"), rootDir.resolve("spiele/sternenreise/src/main/assets/sternenreise/stimme.txt"))
            it.systemProperty("robolectric.dependency.repo.id", "mirror")
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        }
    }
    lint { abortOnError = true; checkReleaseBuilds = false }
}

if (downloads) androidComponents.onVariants { v -> if (v.flavorName == "handy" || v.flavorName == "fold") v.sources.manifests.addStaticManifestFile("src/downloads/AndroidManifest.xml") }
if (auto) androidComponents.onVariants { v -> if (v.flavorName == "handy" || v.flavorName == "fold") v.sources.manifests.addStaticManifestFile("src/auto/AndroidManifest.xml") }
androidComponents.onVariants { v -> if ((v.flavorName == "handy" || v.flavorName == "fold") && (games || v.buildType == "debug")) v.sources.manifests.addStaticManifestFile("src/spielenTouch/AndroidManifest.xml") }

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core"))
    implementation(libs.coroutines.android)
    implementation(libs.core.ktx)
    implementation(libs.appcompat)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.hls)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.session)
    implementation(libs.media3.ui)
    implementation(libs.media3.ffmpeg)
    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    implementation(libs.cast.framework)
    implementation(libs.mediarouter)
    implementation(libs.window)
    "tvImplementation"(libs.zxing)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.window.testing)
    debugImplementation(libs.compose.ui.test.manifest)
}
