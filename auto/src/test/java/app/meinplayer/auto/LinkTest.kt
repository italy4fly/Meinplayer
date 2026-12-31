package app.meinplayer.auto

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageInfo
import android.content.pm.ServiceInfo
import android.content.pm.Signature
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.draht.Draht
import app.meinplayer.draht.Ear
import app.meinplayer.draht.FakeHost
import app.meinplayer.draht.Hello
import app.meinplayer.draht.Host
import app.meinplayer.draht.HostStub
import app.meinplayer.draht.No
import app.meinplayer.draht.Why
import app.meinplayer.draht.Wish
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Die echte Bindung, so weit sie ohne zweite App geht. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LinkTest {
    private val app = ApplicationProvider.getApplicationContext<CarApp>()
    private val link = BoundLink(app, app.scope, app.io)
    private val fake = FakeHost()
    private val name = ComponentName(Draht.HOST, Draht.SERVICE)
    private val heard = mutableListOf<String>()
    private val user = object : LinkUser { override fun tied() { heard += link.tie.name }; override fun changed() { heard += "changed" }; override fun ended(ticket: String, no: No) { heard += "ended ${no.why}" } }

    @Suppress("DEPRECATION")
    private fun install(signature: String = "aa", service: Boolean = true, permission: String? = Draht.PERMISSION) {
        val p = shadowOf(app.packageManager); p.getInternalMutablePackageInfo(app.packageName).signatures = arrayOf(Signature("aa"))
        p.installPackage(PackageInfo().apply { packageName = Draht.HOST; signatures = arrayOf(Signature(signature)); applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = Draht.HOST } })
        if (service) p.addOrUpdateService(ServiceInfo().apply { packageName = Draht.HOST; name = Draht.SERVICE; this.permission = permission; exported = true })
    }
    private fun answers(host: Host = fake, check: () -> Unit = { }) = shadowOf(app).setComponentNameAndServiceForBindService(name, HostStub(host, check) { })
    private val wire get() = shadowOf(app).boundServiceConnections.single()

    @Test fun `findet die Haupt-App und hört zu`() {
        install(); answers(); link.hold(user); until { link.tie == Tie.READY }; assertNotNull(link.host); assertEquals(Draht.HOST, shadowOf(app).nextStartedService?.component?.packageName ?: Draht.HOST)
        fake.changed(); idle(); link.host!!.start(Wish("movie:55")); fake.end(No(Why.PHONE)); idle(); assertEquals(listOf("READY", "changed", "ended PHONE"), heard)
        val other = object : LinkUser { override fun tied() = Unit; override fun changed() = Unit }; link.hold(other); assertEquals("Ein Draht für alle", 1, fake.calls.count { it == "hello" })
        link.drop(other); assertNotNull(link.host); link.drop(user); assertNull(link.host); assertEquals(1, shadowOf(app).unboundServiceConnections.size)
    }

    @Test fun `gelöst wird erst, wenn die letzte Stelle drüben ist`() {
        install(); answers(); link.hold(user); until { link.tie == Tie.READY }; val stop = CompletableDeferred<Unit>(); link.drop(user, stop); idle(1_000); assertEquals(0, shadowOf(app).unboundServiceConnections.size); stop.complete(Unit); idle(); assertEquals(1, shadowOf(app).unboundServiceConnections.size)
        link.hold(user); until { link.tie == Tie.READY }; link.drop(user, CompletableDeferred<Unit>()); idle(4_000); assertEquals("Aber nicht ewig", 2, shadowOf(app).unboundServiceConnections.size)
    }

    @Test fun `sagt, was fehlt, und merkt es, wenn es da ist`() {
        link.hold(user); assertEquals(Tie.MISSING, link.tie); install(service = false); idle(5_000); assertEquals(Tie.HOST_TOO_OLD, link.tie); install(); answers(); idle(5_000); until { link.tie == Tie.READY }
    }

    @Test fun `fremd unterschrieben oder ohne Schloss gilt nicht`() {
        install("bb"); assertEquals(Tie.MISMATCH, BoundLink.obstacle(app)); install(permission = null); assertEquals(Tie.MISMATCH, BoundLink.obstacle(app)); install(permission = "x"); assertEquals(Tie.MISMATCH, BoundLink.obstacle(app)); install(); assertNull(BoundLink.obstacle(app))
        shadowOf(app.getSystemService(UserManager::class.java)).setUserUnlocked(false); assertEquals(Tie.LOCKED, BoundLink.obstacle(app))
    }

    @Test fun `weist sie uns ab, passen die Apps nicht zusammen`() { install(); answers { throw SecurityException("Nicht für dich") }; link.hold(user); until { link.tie == Tie.MISMATCH }; assertNull(link.host) }

    @Test fun `zu alt oder zu neu`() {
        fun fit(hello: Hello) = object : Host by fake { override fun hello(protocol: Int, ear: Ear) = hello }
        install(); answers(fit(Hello(Draht.PROTOCOL + 2, Draht.PROTOCOL + 1))); link.hold(user); until { link.tie == Tie.CAR_TOO_OLD }; assertNull(link.host); link.drop(user)
        answers(fit(Hello(0, 0))); link.hold(user); until { link.tie == Tie.HOST_TOO_OLD }; assertNull(link.host)
    }

    @Test fun `nach Absturz und Aktualisierung geht es von vorn los`() {
        install(); answers(); link.hold(user); until { link.tie == Tie.READY }
        val first: ServiceConnection = wire; first.onServiceDisconnected(name); assertEquals(Tie.RESTARTING, link.tie); assertNull(link.host)
        first.onServiceConnected(name, HostStub(fake, { }) { }); until { link.tie == Tie.READY }
        first.onBindingDied(name); assertFalse(link.host != null); until { link.tie == Tie.READY }; assertTrue(wire !== first); assertEquals(3, fake.calls.count { it == "hello" })
    }

    @Test fun `gibt sich ein anderer als Haupt-App aus, passiert nichts`() { install(); shadowOf(app).setComponentNameAndServiceForBindService(ComponentName("fremd.app", "X"), HostStub(fake, { }) { }); link.hold(user); idle(); assertNull(link.host); assertTrue(fake.calls.isEmpty()) }

    @Test fun `bindet nur und startet nichts`() { install(); answers(); link.hold(user); until { link.tie == Tie.READY }; assertNull(shadowOf(app).nextStartedActivity as Intent?) }
}
