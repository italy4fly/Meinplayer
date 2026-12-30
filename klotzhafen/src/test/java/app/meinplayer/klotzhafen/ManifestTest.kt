package app.meinplayer.klotzhafen

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Prüft das fertig zusammengeführte Manifest: nichts, was ins Internet, zu Werbung oder zu Daten führt. */
class ManifestTest {
    private val text = File(System.getProperty("manifest")!!).readText()

    @Test fun noPermissionThatReachesOut() {
        val asked = Regex("<uses-permission[^>]*android:name=\"([^\"]+)\"").findAll(text).map { it.groupValues[1] }.toList()
        assertTrue("Unerwartet: $asked", asked.all { it.endsWith("DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION") })
        for (bad in listOf("INTERNET", "NETWORK_STATE", "AD_ID", "RECORD_AUDIO", "BILLING", "<service")) assertFalse(bad, bad in text)
    }

    @Test fun runsOnTabletAndTelevision() {
        for (need in listOf("android.intent.category.LAUNCHER", "LEANBACK_LAUNCHER", "android:banner=", "android:minSdkVersion=\"26\"", "android:versionName=\"0.1\"", "package=\"app.meinplayer.klotzhafen\"")) assertTrue(need, need in text)
        assertTrue(Regex("hardware.touchscreen\"\\s+android:required=\"false\"").containsMatchIn(text)); assertFalse("android:required=\"true\"" in text)
    }
}
