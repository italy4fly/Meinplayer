import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.desktop)
}

val appVersion = "3.0.0"
val vlcVersion = "3.0.23.1"

/** Die Symbole der Android-App: Die Zeichnungen kommen mit, dazu ein R wie auf dem Handy. */
abstract class Symbols : DefaultTask() {
    @get:InputDirectory abstract val drawables: DirectoryProperty
    @get:OutputDirectory abstract val code: DirectoryProperty
    @get:OutputDirectory abstract val files: DirectoryProperty

    @TaskAction fun run() {
        val all = drawables.get().asFile.listFiles { f -> f.extension == "xml" }!!.filter { "<vector" in it.readText() }.sortedBy { it.name }
        files.get().asFile.resolve("symbole").run { deleteRecursively(); mkdirs(); all.forEach { it.copyTo(resolve(it.name)) } }
        code.get().asFile.resolve("app/meinplayer/R.kt").run {
            parentFile.mkdirs()
            writeText(
                "package app.meinplayer\n\nobject R {\n    @Suppress(\"ConstPropertyName\")\n    object drawable {\n" +
                    all.withIndex().joinToString("") { (i, f) -> "        const val ${f.nameWithoutExtension} = $i\n" } +
                    "    }\n\n    internal val files = arrayOf(${all.joinToString { "\"${it.nameWithoutExtension}\"" }})\n}\n",
            )
        }
    }
}

val symbols = tasks.register<Symbols>("symbols") {
    drawables = rootProject.layout.projectDirectory.dir("app/src/main/res/drawable")
    code = layout.buildDirectory.dir("symbole/kotlin")
    files = layout.buildDirectory.dir("symbole/resources")
}

sourceSets.main {
    // Daten, Regeln und Seiten, die auch die Handy-App benutzt.
    kotlin.srcDir("../gemeinsam")
    kotlin.srcDir(symbols.flatMap { it.code })
    resources.srcDir(symbols.flatMap { it.files })
}

sourceSets.test { kotlin.srcDir("../gemeinsam-test") }

java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(libs.jb.lifecycle.runtime)
    implementation(libs.jb.lifecycle.viewmodel)
    implementation(libs.coroutines.swing)
    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    implementation(libs.vlcj)
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(compose.desktop.uiTestJUnit4)
}

/** Holt den VLC-Kern für Windows und lässt weg, was ein reiner Player nicht braucht. */
val fetchVlc = tasks.register("fetchVlc") {
    val zip = layout.buildDirectory.file("vlc/vlc-$vlcVersion.nupkg")
    val into = layout.buildDirectory.dir("vlc/windows-x64/vlc")
    val license = rootProject.file("LICENSE")
    inputs.property("version", vlcVersion)
    outputs.dir(into)
    doLast {
        val file = zip.get().asFile
        if (!file.exists()) {
            file.parentFile.mkdirs()
            val part = File(file.path + ".part")
            uri("https://api.nuget.org/v3-flatcontainer/videolan.libvlc.windows/$vlcVersion/videolan.libvlc.windows.$vlcVersion.nupkg").toURL().openStream().use { i -> part.outputStream().use { i.copyTo(it) } }
            check(part.renameTo(file))
        }
        val skip = setOf("access_output", "stream_out", "mux", "visualization", "meta_engine", "services_discovery", "lua", "keystore", "logger", "video_splitter", "gui", "control")
        val target = into.get().asFile.apply { deleteRecursively() }
        ZipFile(file).use { z ->
            z.entries().asSequence().filter { !it.isDirectory && it.name.startsWith("build/x64/") }.forEach { e ->
                val path = e.name.removePrefix("build/x64/")
                val parts = path.split('/')
                val wanted = path in setOf("libvlc.dll", "libvlccore.dll") || parts[0] == "plugins" && parts.last().endsWith(".dll") && parts[1] !in skip
                if (wanted) target.resolve(path).run { parentFile.mkdirs(); z.getInputStream(e).use { i -> outputStream().use { i.copyTo(it) } } }
            }
        }
        check(target.resolve("libvlc.dll").exists())
        // MeinPlayer steht unter der GPL, VLC unter der LGPL: Der Text der Lizenz reist mit.
        license.copyTo(target.resolve("LIZENZ.txt"), overwrite = true)
    }
}

compose.desktop {
    application {
        mainClass = "app.meinplayer.MainKt"
        jvmArgs += listOf("-Xmx768m", "-XX:MaxHeapFreeRatio=30", "-XX:MinHeapFreeRatio=15", "-XX:G1PeriodicGCInterval=20000", "-Dfile.encoding=UTF-8", "--enable-native-access=ALL-UNNAMED")
        nativeDistributions {
            targetFormats(TargetFormat.Exe)
            packageName = "MeinPlayer-PC"
            packageVersion = appVersion
            description = "MeinPlayer-PC"
            vendor = "Mascaro Intelligence"
            copyright = "GPL-3.0"
            appResourcesRootDir = layout.buildDirectory.dir("vlc")
            modules("java.instrument", "java.management", "jdk.unsupported", "jdk.crypto.ec", "java.naming")
            windows {
                iconFile = file("symbol.ico")
                menu = true
                shortcut = true
                perUserInstall = true
                // Daran erkennt Windows eine neue Version derselben App.
                upgradeUuid = "7b0e6c52-6a1f-4a0c-9d5e-3f0b7a6d21c4"
            }
        }
    }
}
if (System.getProperty("os.name").startsWith("Windows")) tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(fetchVlc) }

tasks.test {
    maxParallelForks = 2
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
