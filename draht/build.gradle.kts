import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
}

// Der Draht zwischen MeinPlayer und MeinPlayer Auto: was die beiden Apps einander sagen, und sonst nichts. Die Regeln dazu stehen in Host.kt.
android {
    namespace = "app.meinplayer.draht"
    compileSdk = 36

    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { aidl = true }
    // Die erfundene Haupt-App und die gemeinsamen Regeln benutzen auch die Tests der beiden Apps.
    sourceSets["test"].java.srcDir("src/testFakes/java")
    sourceSets["test"].resources.srcDir("src/testFakes/resources")
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            it.systemProperty("robolectric.dependency.repo.id", "mirror")
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        }
    }
    lint { abortOnError = true }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    api(libs.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
