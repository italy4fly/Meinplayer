package app.meinplayer

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED
import android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
import android.app.ApplicationExitInfo
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BlackBoxTest {
    @get:Rule val folder = TemporaryFolder()
    private val before = Thread.getDefaultUncaughtExceptionHandler()
    private var now = 1_790_000_000_000
    private var known = listOf<String>()
    private val dir by lazy { File(folder.root, "berichte") }
    private fun box() = BlackBox(dir, { known }) { now++ }
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @After fun tearDown() = Thread.setDefaultUncaughtExceptionHandler(before)

    @Test fun crashIsWrittenAndPassedOn() {
        val passed = mutableListOf<Throwable>()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> passed += e }
        val box = box()
        box.install(); box.install()
        val e = IllegalStateException("http://panel.example/live/anna/geheim/1.ts", IOException("Unable to resolve host \"panel.example\""))
        Thread({ throw e }, "OkHttp panel.example").run { start(); join() }
        assertSame("Android muss den Absturz weiterhin sehen, und zwar genau einmal", e, passed.single())
        assertTrue(box.any.value)
        val text = box().text()
        for (want in listOf(BuildConfig.VERSION_NAME, "API 35", "Absturz in OkHttp\n", "java.lang.IllegalStateException", "Ursache: java.io.IOException", "BlackBoxTest.crashIsWrittenAndPassedOn(BlackBoxTest.kt:")) assertTrue("$want fehlt in\n$text", want in text)
        for (bad in listOf("panel", "anna", "geheim/")) assertFalse(text, bad in text)
    }

    @Test fun evenOutOfMemoryIsPassedOn() {
        var passed: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, e -> passed = e }
        val box = BlackBox(dir, { throw OutOfMemoryError() })
        box.install()
        Thread { throw IllegalStateException("x") }.run { start(); join() }
        assertTrue(passed is IllegalStateException)
    }

    @Test fun onlyTheLastFiveStay() {
        val box = box()
        repeat(8) { box.crashed("main", IllegalStateException("Nummer $it")) }
        val text = box.text()
        assertEquals(listOf(7, 6, 5, 4, 3), Regex("Nummer (\\d)").findAll(text).map { it.groupValues[1].toInt() }.toList())
        box.clear()
        assertFalse(box.any.value); assertEquals("", box.text()); assertFalse(box().any.value)
    }

    @Test fun sharedTextStaysSmallEnoughForAndroid() {
        val box = box()
        fun big(n: Int): Throwable = IllegalStateException("wort ".repeat(900), if (n == 0) null else big(n - 1)).apply { stackTrace = Array(60) { StackTraceElement("app.meinplayer.playback.EtwasMitLangemNamen", "methode$it", "EtwasMitLangemNamen.kt", it) } }
        repeat(5) { box.crashed("main", big(8)) }
        val text = box.text()
        assertTrue("${text.length}", text.length in 50_000..61_000 && text.trimEnd().endsWith("gekürzt"))
    }

    @Test fun sideJobsDoNotEndTheApp() = runBlocking {
        var crashed: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, e -> crashed = e }
        val box = box()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + box.handler)
        fun fail() = scope.launch { throw IllegalStateException("Nebensache") }
        fail().join()
        assertEquals(null, crashed)
        // Die App lebt: Der Scope nimmt weiter Arbeit an.
        val done = CompletableDeferred<Unit>(); scope.launch { done.complete(Unit) }; done.await()
        repeat(20) { fail().join() }
        assertEquals("Derselbe Fehler verdrängt nicht alles andere", 1, dir.listFiles { f -> f.name.endsWith(".txt") }!!.size)
        assertTrue("lief weiter" in box.text())

        scope.launch { throw OutOfMemoryError("voll") }.join()
        assertTrue("Voller Speicher bleibt ein Absturz", crashed is OutOfMemoryError)
        crashed = null
        scope.launch { throw NoSuchMethodError("x") }.join()
        assertTrue(crashed is NoSuchMethodError)
    }

    @Test fun lateKnownNamesGoWhenSharing() {
        val box = box()
        box.crashed("main", IllegalStateException("anna wollte rein"))
        assertTrue("anna" in box.text())
        known = listOf("anna")
        assertFalse("anna" in box.text())
    }

    @Test fun androidTellsWhatTheAppMissed() {
        val manager = shadowOf(context.getSystemService(ActivityManager::class.java))
        fun end(reason: Int, at: Long, text: String? = null, importance: Int = IMPORTANCE_FOREGROUND) =
            manager.addApplicationExitInfo(ApplicationExitInfoBuilder.newBuilder().setReason(reason).setTimestamp(at).setImportance(importance).setDescription(text).setPss(204_800).build())
        end(ApplicationExitInfo.REASON_CRASH_NATIVE, 1_000, "signal 11 bei http://panel.example/live/anna/geheim/1.ts")
        end(ApplicationExitInfo.REASON_CRASH, 2_000, "hat die App selbst schon aufgeschrieben")
        end(ApplicationExitInfo.REASON_LOW_MEMORY, 3_000, "aufgeraeumt", IMPORTANCE_CACHED)
        end(ApplicationExitInfo.REASON_OTHER, 4_000, "irgendwas")
        end(ApplicationExitInfo.REASON_OTHER, 5_000, "MemoryLimiter:AnonSwap")
        end(ApplicationExitInfo.REASON_USER_REQUESTED, 6_000, "weggewischt")
        val box = box()
        box.review(context)
        val text = box.text()
        for (want in listOf("nativen Teil", "Speichergrenze", "200 MB")) assertTrue("$want fehlt in\n$text", want in text)
        for (not in listOf("panel", "geheim/", "selbst schon", "aufgeraeumt", "irgendwas", "weggewischt")) assertFalse("$not in\n$text", not in text)
        box.clear()
        box().review(context)
        assertFalse("Jedes Ende nur einmal", box().any.value)
        end(ApplicationExitInfo.REASON_ANR, 7_000, "Input dispatching timed out")
        end(ApplicationExitInfo.REASON_LOW_MEMORY, 8_000)
        end(ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE, 9_000)
        box().review(context)
        assertEquals(3, box().text().split("----").size)
    }

    @Test fun fromAHangOnlyTheMainThreadStays() {
        val trace = "\"OkHttp panel.example\" prio=5\n  at a.b(C.java:1)\n\n\"main\" prio=5 tid=1 Blocked\n  | group=\"main\"\n  at app.meinplayer.X.run(X.kt:12)\n  - waiting to lock <0x0a> (a java.lang.Object) held by thread 5\n\n\"x\"\n  at d.e(F.java:2)\n"
        assertEquals("    at app.meinplayer.X.run(X.kt:12)\n    - waiting to lock <0x0a> (a java.lang.Object) held by thread 5\n", box().mainThread(trace.lineSequence()))
    }
}
