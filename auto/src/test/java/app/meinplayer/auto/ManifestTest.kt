package app.meinplayer.auto

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.draht.Draht
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Prüft das fertig zusammengeführte Manifest gegen die Regeln für geparkte Spiele und gegen alles, was hier nie stehen darf. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ManifestTest {
    private val app = ApplicationProvider.getApplicationContext<CarApp>()
    private val text = File(System.getProperty("manifest")!!).readText()

    @Test fun isAGame() {
        assertEquals(ApplicationInfo.CATEGORY_GAME, app.applicationInfo.category)
        assertTrue("android:appCategory=\"game\"" in text && "android.intent.category.CAR_LAUNCHER" in text)
    }

    @Test fun oneCarPageAndOnePhonePage() {
        fun pages(category: String) = app.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category).setPackage(app.packageName), PackageManager.GET_META_DATA).map { it.activityInfo }
        val car = pages("android.intent.category.CAR_LAUNCHER").single()
        val phone = pages(Intent.CATEGORY_LAUNCHER).single()
        assertEquals(CarActivity::class.java.name, car.name); assertTrue(car.exported); assertNull(car.metaData)
        assertEquals(PhoneActivity::class.java.name, phone.name)
        assertFalse("Sonst holt das Öffnen am Handy die Seite aus dem Auto", car.taskAffinity == phone.taskAffinity)
    }

    /** Diese Umstellungen verlangt Google, damit ein Wechsel der Anzeige die Seite nicht neu aufbaut. */
    @Test fun survivesConfigurationChanges() {
        val want = ActivityInfo.CONFIG_SCREEN_SIZE or ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE or ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_LAYOUT or ActivityInfo.CONFIG_DENSITY or ActivityInfo.CONFIG_UI_MODE
        val car = app.packageManager.getActivityInfo(ComponentName(app, CarActivity::class.java), 0)
        assertEquals(want, car.configChanges and want)
    }

    @Test fun nothingForbidden() {
        for (bad in listOf("distractionOptimized", "com.google.android.gms.car.application", "automotive_app_desc", "androidx.car.app", "category.NAVIGATION", "SYSTEM_ALERT_WINDOW", "FOREGROUND_SERVICE",
            "ACCESS_BACKGROUND_LOCATION", "RECEIVE_BOOT_COMPLETED", "WAKE_LOCK", "permission.INTERNET", "SCHEDULE_EXACT_ALARM", "USE_FULL_SCREEN_INTENT", "<service", "screenOrientation", "android.hardware.type.automotive", "android:required=\"true\""))
            assertFalse("$bad steht im Manifest", bad in text)
    }

    /** Was hier dazukommt, soll jemand gewollt haben. Den Zustand des Netzes liest der Player. Ohne Internet kann auch eine fehlerhafte Seite nichts hinausschicken. */
    @Test fun onlyThesePermissions() = assertEquals(
        setOf("android.permission.ACCESS_COARSE_LOCATION", "android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_NETWORK_STATE", Draht.PERMISSION),
        Regex("<uses-permission[^>]*android:name=\"([^\"]+)\"").findAll(text).map { it.groupValues[1] }.filterNot { it.endsWith("DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION") }.toSet(),
    )

    @Test fun theWireIsSignedAndTheOtherAppVisible() {
        assertTrue(Regex("<permission[^>]*android:name=\"${Regex.escape(Draht.PERMISSION)}\"[^>]*android:protectionLevel=\"signature\"").containsMatchIn(text))
        assertTrue("<package android:name=\"${Draht.HOST}\"" in text); assertEquals(Draht.CAR, app.packageName)
    }

    @Test fun name() = assertEquals("4.7", BuildConfig.VERSION_NAME)
}
