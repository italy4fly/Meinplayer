package app.meinplayer.car

import android.app.Application
import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.content.pm.Signature
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.draht.Draht
import app.meinplayer.draht.Ear
import app.meinplayer.draht.Hello
import app.meinplayer.draht.HostProxy
import app.meinplayer.draht.ICarHost
import app.meinplayer.draht.No
import app.meinplayer.draht.Wish
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder

/** Die Tür zur Auto-App: richtig angemeldet und für alle anderen zu. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CarServiceTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val own = Signature("aa"); private val foreign = Signature("bb")

    private fun install(name: String, uid: Int, by: Signature) {
        @Suppress("DEPRECATION")
        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = name; signatures = arrayOf(by); applicationInfo = ApplicationInfo().apply { packageName = name; this.uid = uid } })
        shadowOf(app.packageManager).setPackagesForUid(uid, name)
    }

    @Test fun declaredBehindItsPermission() {
        val s = app.packageManager.getServiceInfo(ComponentName(Draht.HOST, Draht.SERVICE), 0)
        assertEquals(CarService::class.java.name, s.name); assertTrue(s.exported); assertEquals(Draht.PERMISSION, s.permission)
        @Suppress("DEPRECATION")
        assertEquals(PermissionInfo.PROTECTION_SIGNATURE, app.packageManager.getPermissionInfo(Draht.PERMISSION, 0).protectionLevel and PermissionInfo.PROTECTION_MASK_BASE)
    }

    /** Im Auto erscheint nur die eigene App dafür. */
    @Test fun theMainAppIsNoGameAndNotInTheCar() {
        assertFalse(app.applicationInfo.category == ApplicationInfo.CATEGORY_GAME)
        assertTrue(app.packageManager.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory("android.intent.category.CAR_LAUNCHER"), PackageManager.MATCH_ALL).none { it.activityInfo.packageName == app.packageName })
    }

    @Test fun onlyTheSignedCarAppGetsIn() {
        install(app.packageName, Process.myUid(), own); install(Draht.CAR, 20_001, own); install("fremde.app", 20_002, own); install("fremde.app2", 20_003, foreign)
        val host = HostProxy(ICarHost.Stub.asInterface(Robolectric.buildService(CarService::class.java).create().get().onBind(null)))
        for (uid in listOf(20_002, 20_003, 20_004)) { ShadowBinder.setCallingUid(uid); assertThrows("$uid", SecurityException::class.java) { host.home() }; assertThrows(SecurityException::class.java) { host.open("", 0, 0) } }
        ShadowBinder.setCallingUid(20_001); assertEquals(Hello(Draht.PROTOCOL, Draht.OLDEST), host.hello(1, object : Ear { override fun ended(ticket: String, no: No) = Unit; override fun changed() = Unit }))
        assertNotNull(host.start(Wish("movie:1")).no)
    }

    @Test fun theSameNameWithAnotherSignatureStaysOut() {
        install(app.packageName, Process.myUid(), own); install(Draht.CAR, 20_001, foreign)
        assertThrows(SecurityException::class.java) { CarService.admit(app, 20_001) }
    }
}
