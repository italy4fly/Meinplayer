package app.meinplayer

import android.os.Looper
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestDispatcher
import kotlin.coroutines.CoroutineContext

/**
 * Lässt in Tests alles, was zur Oberfläche gehört, auf dem Hauptfaden laufen, so wie es auf jedem Gerät ist. Gehört in jede
 * Testregel, die etwas aus dieser App zeigt. Jede Regel braucht ihren eigenen.
 *
 * Von sich aus nimmt die Testregel einen UnconfinedTestDispatcher. Damit läuft eine Coroutine auf dem Faden weiter, der sie
 * weckt: Setzt ein Arbeitsfaden einen StateFlow, so läuft auf ihm auch gleich der Recomposer los und stellt das nächste Bild
 * in die Testuhr. Dreht der Hauptfaden die Uhr genau dann weiter, bevor sich die Coroutine des Bildes schlafen gelegt hat, so
 * setzt und misst der Arbeitsfaden das ganze Bild. Misst der Hauptfaden zur selben Zeit, stirbt irgendein Test mit
 * «performMeasureAndLayout called during measure layout», «Detected multithreaded access to SnapshotStateObserver» oder
 * «LayoutNode should be attached to an owner». Auf einem Gerät geht das nicht: Dort stellt der AndroidUiDispatcher jede
 * Fortsetzung auf den Hauptfaden.
 *
 * Auf dem Hauptfaden läuft hier alles sofort weiter wie bisher. Was ein anderer Faden weckt, kommt ohne Verzögerung in die
 * Testuhr, und die dreht nur der Hauptfaden. Ein StandardTestDispatcher für alles hielte die Fäden genauso auseinander, stellt
 * aber auch die Reihenfolge auf dem Hauptfaden um: Auf einem vollen Rechner gingen damit in den Fernsehtests Tasten verloren.
 */
// Der Konstruktor von TestDispatcher ist verborgen, die Testregel nimmt aber nichts anderes an.
@Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
class UiThread : TestDispatcher() {
    override val scheduler = TestCoroutineScheduler()
    private val clock = StandardTestDispatcher(scheduler)

    /** Immer ja: Die Testregel fragt schon beim Anlegen der Coroutine, und da ist noch offen, wer sie einmal weckt. */
    override fun isDispatchNeeded(context: CoroutineContext) = true

    override fun dispatch(context: CoroutineContext, block: Runnable) = if (Looper.getMainLooper().isCurrentThread) block.run() else clock.dispatch(context, block)

    /** yield() darf nicht sofort weiterlaufen: Die Coroutine ist da noch gar nicht angehalten. */
    @InternalCoroutinesApi
    override fun dispatchYield(context: CoroutineContext, block: Runnable) = clock.dispatch(context, block)
}
