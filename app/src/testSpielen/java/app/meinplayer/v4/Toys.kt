package app.meinplayer.v4

import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import app.meinplayer.heldenkino.Btn as CinemaBtn
import app.meinplayer.heldenkino.Deed
import app.meinplayer.heldenkino.Id as CinemaId
import app.meinplayer.heldenkino.Page as CinemaPage
import app.meinplayer.heldenkino.Tab
import app.meinplayer.inselretter.Btn as IsleBtn
import app.meinplayer.inselretter.Id as IsleId
import app.meinplayer.inselretter.Page as IslePage
import app.meinplayer.klotzhafen.Phase
import app.meinplayer.klotzhafen.Tile
import app.meinplayer.klotzhafen.Top
import app.meinplayer.spiel.GameActivity
import app.meinplayer.spielen.HeldenkinoActivity
import app.meinplayer.spielen.InselretterActivity
import app.meinplayer.spielen.KlotzhafenActivity
import app.meinplayer.spielen.SternenreiseActivity
import app.meinplayer.spielen.WuerfelweltActivity
import app.meinplayer.wuerfelwelt.Btn as CubeBtn
import app.meinplayer.wuerfelwelt.Id as CubeId
import app.meinplayer.wuerfelwelt.Page as CubePage
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowTextToSpeech
import java.time.Duration
import java.util.Locale

/**
 * Ein Spiel, so wie es der Rahmen sieht. Damit gilt eine Prüfung für alle fünf.
 * @param second eine Sekunde  @param touch ein Tipp, der nichts verändert  @param calm eine Seite, auf der das Radio steht  @param menu etwas liegt vor dem Spiel
 */
class Toy<A : GameActivity<*, *, *>>(
    val id: String, val page: Class<A>, val start: (A) -> Unit, val second: (A) -> Unit, val touch: (A) -> Unit, val calm: (A) -> Unit, val menu: (A) -> Unit, val finish: (A) -> Unit, val wake: (A) -> Unit, val close: (A) -> Unit,
    val words: (A) -> String?, val night: (A) -> Boolean, val over: (A) -> Boolean, val soonWords: String, val nightWords: String, val sound: ((A) -> Unit)?, val silent: (A) -> Boolean,
)
private fun sixty(step: () -> Unit) = repeat(60) { step() }

val HARBOUR = Toy("klotzhafen", KlotzhafenActivity::class.java, { it.play.press(Tile.START) }, { sixty(it.play::step) }, { it.play.hover(4); it.play.leave() }, { if (it.play.phase != Phase.MENU) it.play.press(Top.MOON) }, { it.play.press(Top.MOON) }, { it.play.press(Top.MOON); it.play.press(Tile.DONE) }, { it.play.press(Tile.WAKE) }, { it.play.press(Tile.CLOSE) },
    { it.play.words }, { it.play.phase == Phase.NIGHT }, { it.play.over }, app.meinplayer.klotzhafen.SOON_WORDS, app.meinplayer.klotzhafen.NIGHT_WORDS, { it.play.press(Top.SOUND) }, { !it.play.sound })
private fun HeldenkinoActivity.go(b: CinemaBtn, n: Int = 0) = play.press(CinemaId(b, n))
val CINEMA = Toy("heldenkino", HeldenkinoActivity::class.java, { a -> a.go(CinemaBtn.START); if (a.play.page != CinemaPage.FOYER) { a.go(CinemaBtn.OPTION, 2); a.go(CinemaBtn.HOME) } }, { sixty(it.play::step) }, { it.go(CinemaBtn.CELL) }, { if (it.play.page != CinemaPage.FOYER) it.go(CinemaBtn.HOME) }, { it.go(CinemaBtn.MOON) }, { it.go(CinemaBtn.FINISH) }, { it.play.tap(CinemaId(CinemaBtn.WAKE)) }, { it.go(CinemaBtn.CLOSE) },
    { it.play.words }, { it.play.page == CinemaPage.NIGHT }, { it.play.over }, app.meinplayer.heldenkino.SOON_WORDS, app.meinplayer.heldenkino.NIGHT_WORDS, { it.go(CinemaBtn.SOUND) }, { !it.play.sound })
private fun InselretterActivity.go(b: IsleBtn, n: Int = 0) = play.press(IsleId(b, n))
val ISLES = Toy("inselretter", InselretterActivity::class.java, { a -> a.go(IsleBtn.START); repeat(2) { if (a.play.page != IslePage.HOME) a.go(IsleBtn.HOME) } }, { sixty(it.play::step) }, { it.go(IsleBtn.CELL) }, { a -> repeat(2) { if (a.play.page != IslePage.HOME) a.go(IsleBtn.HOME) } }, { it.go(IsleBtn.MOON) }, { it.go(IsleBtn.FINISH) }, { it.play.tap(IsleId(IsleBtn.WAKE)) }, { it.go(IsleBtn.CLOSE) },
    { it.play.words }, { it.play.page == IslePage.NIGHT }, { it.play.over }, app.meinplayer.inselretter.SOON_WORDS, app.meinplayer.inselretter.NIGHT_WORDS, { it.go(IsleBtn.SOUND) }, { !it.play.sound })
private fun WuerfelweltActivity.go(b: CubeBtn, n: Int = 0) = play.press(CubeId(b, n))
val CUBES = Toy("wuerfelwelt", WuerfelweltActivity::class.java, { it.go(CubeBtn.START) }, { sixty(it.play::step) }, { it.go(CubeBtn.CELL) }, { if (it.play.page != CubePage.WORLD) it.go(CubeBtn.HOME) }, { it.go(CubeBtn.MOON) }, { it.go(CubeBtn.FINISH) }, { it.play.tap(CubeId(CubeBtn.WAKE)) }, { it.go(CubeBtn.CLOSE) },
    { it.play.words }, { it.play.page == CubePage.NIGHT }, { it.play.over }, app.meinplayer.wuerfelwelt.SOON_WORDS, app.meinplayer.wuerfelwelt.NIGHT_WORDS, { it.go(CubeBtn.SOUND) }, { !it.play.sound })
/** Ein „Fertig für heute“ gibt es hier nicht, und der Ton gehört der Seite. Vor dem Spiel liegt die Frage nach der PIN. */
val JOURNEY = Toy("sternenreise", SternenreiseActivity::class.java, { it.play.at("home"); it.play.touch() }, { it.play.second() }, { it.play.touch() }, { it.play.at("home") }, { it.play.askParents() }, { }, { it.play.wake() }, { it.play.leave() },
    { it.play.words }, { it.play.night }, { it.play.over }, app.meinplayer.sternenreise.SOON_WORDS, app.meinplayer.sternenreise.NIGHT_WORDS, null, { false })
val FOUR: List<Toy<out GameActivity<*, *, *>>> = listOf(HARBOUR, CINEMA, ISLES, CUBES)
val FIVE = FOUR + JOURNEY

/** Ein Held und ein Film, in dem etwas geschieht. Danach steht das Kind vor „Film ab“. */
fun HeldenkinoActivity.film() { start(); go(CinemaBtn.FILM); repeat(play.film!!.panels.size) { go(CinemaBtn.PANEL, it); go(CinemaBtn.TAB, Tab.DEED.ordinal); go(CinemaBtn.OPTION, Deed.RESCUE.ordinal) } }
private fun HeldenkinoActivity.start() { if (play.page == CinemaPage.HELLO) CINEMA.start(this) }

/** Spiele in der App, mit ihrer echten Spielzeit. Ein Spiel bewegt sich immer: Seine Uhr läuft hier nur, wenn man sie weiterstellt. */
abstract class ToyRobot : GameRobot() {
    protected fun <A : GameActivity<*, *, *>> Toy<A>.open(block: ActivityScenario<A>.() -> Unit) { ui.mainClock.autoAdvance = false; ActivityScenario.launch(page).use(block) }
    /** Spielt so viele Sekunden und tippt dabei alle zwanzig etwas an. */
    protected fun <A : GameActivity<*, *, *>> Toy<A>.play(a: A, seconds: Int, hands: Boolean = true) = repeat(seconds) { if (hands && it % 20 == 0) touch(a); second(a) }
    /** So viel ist schon gespielt, in Sekunden. */
    protected fun spent(seconds: Int) = repeat(seconds) { room.time.spend(kid, 1000) }
    protected fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    protected fun frames(n: Int = 40) = repeat(n) { ui.mainClock.advanceTimeByFrame(); pass(50) }
    protected fun quiet(what: String, ok: () -> Boolean) { repeat(400) { pass(50); if (ok()) return; Thread.sleep(2) }; throw AssertionError("Nicht eingetreten: $what") }
    protected fun count(name: String) = ui.onAllNodesWithContentDescription(name).fetchSemanticsNodes(false).size
    protected fun act(block: () -> Unit) { ui.runOnUiThread(block); pass(50) }
    /** Nach dem Spiel wieder auf der Auswahl. */
    protected fun card(text: String) { ui.mainClock.autoAdvance = true; if (nav.stack.lastOrNull() != app.meinplayer.ui.Play) tap("Spielen"); waitFor("Klotzhafen"); ui.onNode(hasScrollAction()).performScrollToNode(hasText(text)); ui.onNodeWithText(text).assertExists() }
    protected fun german(vararg names: String) { ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY); names.forEachIndexed { i, n -> ShadowTextToSpeech.addVoice(Voice(n, Locale.GERMANY, 400 - i, 200, false, emptySet())) } }
    protected val spoken: TextToSpeech get() = ShadowTextToSpeech.getLastTextToSpeechInstance()
    /** Die Stimme des Geräts ist bereit. */
    protected fun speaks() { ui.runOnUiThread { shadowOf(spoken).onInitListener.onInit(TextToSpeech.SUCCESS) }; pass(50) }
}
