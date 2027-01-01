package app.meinplayer.v4

import android.content.pm.PackageManager
import app.meinplayer.AppRobot
import app.meinplayer.Graph
import app.meinplayer.Vermittler
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import java.util.Base64

/** Immer erreichbar ist nur die Fernbedienung. Handy, Tablet und Fold bleiben nicht im Hintergrund wach, und sie verlangen dafür auch nichts. */
class NoVermittlerTest : AppRobot() {
    init { Graph.syncPort = 19_690 }

    @Test fun staysOut() {
        waitFor("Willkommen"); val app = ui.activity.applicationContext as android.app.Application
        ui.runOnUiThread { graph.user.lead(Base64.getEncoder().encodeToString(ByteArray(32))); Vermittler.tend(app) }; ui.waitForIdle()
        assertNull(shadowOf(app).nextStartedService); assertFalse(Vermittler.on.value)
        val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS)
        for (p in listOf("FOREGROUND_SERVICE_CONNECTED_DEVICE", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS")) assertFalse(p, "android.permission.$p" in info.requestedPermissions.orEmpty())
        assertFalse((info.services.orEmpty().map { it.name } + info.receivers.orEmpty().map { it.name }).any { "Vermittler" in it })
        ui.runOnUiThread { graph.sync.leave() }
    }
}
