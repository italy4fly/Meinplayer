package app.meinplayer.klotzhafen

import android.graphics.Insets
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowTextToSpeech

/** Geteilter Bildschirm, hochkant, aufgeklappt, kleines Handy: Auf jeder Seite ist jeder Knopf gross genug und ganz zu sehen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi")
class SizesTest {
    @get:Rule(order = -1) val device = object : org.junit.rules.ExternalResource() { override fun before() { app.meinplayer.spiel.Takes.folder = java.io.File("gibt-es-nicht") }; override fun after() { app.meinplayer.spiel.Takes.folder = null } }
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val play get() = ui.activity.play
    private val density get() = ui.activity.resources.displayMetrics.density
    private fun tick(ms: Long = 100) { ui.mainClock.advanceTimeBy(ms); shadowOf(android.os.Looper.getMainLooper()).idle() }
    private fun node(name: String) = ui.onNodeWithContentDescription(name)
    private fun tap(name: String) { node(name).performClick(); tick() }
    private fun tapField(col: Int) { node("Hafen").performTouchInput { down(Offset(width * (col + .5f) / COLS, height * .5f)); up() }; tick() }
    private fun shot(name: String) = ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/$name.png")
    private val root get() = ui.onNode(isRoot()).fetchSemanticsNode().size
    @Before fun ruhig() { ui.mainClock.autoAdvance = false; tick() }

    private val SemanticsNode.name get() = config.getOrElse(SemanticsProperties.ContentDescription) { listOf("ohne Namen") }.first()
    private fun SemanticsNode.box() = androidx.compose.ui.geometry.Rect(positionInRoot, androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat()))

    /** [least]: So viele Knöpfe müssen es mindestens sein, sonst fehlte einer, ohne dass es auffiele. */
    private fun whole(page: String, least: Int) {
        tick(); val all = ui.onAllNodes(hasClickAction()).fetchSemanticsNodes(); assertTrue("$page: nur ${all.map { it.name }}", all.size >= least)
        for (n in all) {
            val b = n.box(); val slides = generateSequence(n.parent) { it.parent }.any { SemanticsActions.ScrollBy in it.config }
            assertTrue("$page: ${n.name} ist nur ${b.width / density} x ${b.height / density} dp", b.width / density >= 47.9f && b.height / density >= 47.9f)
            assertTrue("$page: ${n.name} ragt hinaus, $b", b.top >= 0 && b.bottom <= root.height + 1 && (slides || b.left >= 0 && b.right <= root.width + 1))
        }
        // Im Menü liegen die Kacheln absichtlich über den Knöpfen dahinter.
        val (front, behind) = all.partition { play.phase == Phase.MENU && it.name in MENU }
        // Verglichen wird, was zu sehen ist: Die geschobenen Fächer verschwinden vor dem Greifhaken.
        for (part in listOf(front, behind)) for (i in part.indices) for (j in 0 until i) assertFalse("$page: ${part[i].name} liegt auf ${part[j].name}", part[i].boundsInRoot.deflate(1f).overlaps(part[j].boundsInRoot))
    }
    private fun everyButton(name: String, wide: Int, high: Int) {
        assertEquals("Das Fenster ist wirklich so gross", wide.toFloat(), root.width / density, 1.1f); assertEquals(high.toFloat(), root.height / density, 1.1f)
        whole("Begrüssung", 1); shot("$name-1-hallo")
        for (c in "Klotzhafen".toSet()) for (n in ui.onAllNodesWithText(c.toString()).fetchSemanticsNodes()) assertTrue("Der Buchstabe $c fehlt: ${n.box()}", n.size.width > 4 * density && n.positionInRoot.x >= 0 && n.box().right <= root.width)
        tap("Los"); tapField(4); tap("Idee"); assertTrue(play.idea != null); whole("Bauen mit Wunsch", 5 + 2 + 12); shot("$name-2-wunsch")
        tap("Farbe"); whole("Farben", 5 + 2 + 12 + COLORS); shot("$name-3-farben"); tap("Farbe Weiss"); assertEquals(COLORS - 1, play.color)
        tap("Pause"); whole("Menü", 4); shot("$name-4-menue"); tap("Neu anfangen"); tapField(6); tap("Pause"); whole("Menü mit alter Stadt", 5); shot("$name-5-menue")
        tap("Fertig für heute"); assertEquals(Phase.NIGHT, play.phase); tick(3000); whole("Nacht", 2); shot("$name-6-nacht")
    }
    @Test @Config(qualifiers = "w480dp-h600dp-port-213dpi") fun everyButtonInHalfAWindow() = everyButton("halb", 480, 600)
    @Test @Config(qualifiers = "w600dp-h960dp-port-213dpi") fun everyButtonUpright() = everyButton("hoch", 600, 960)
    @Test @Config(qualifiers = "w701dp-h841dp-port-xhdpi") fun everyButtonUnfolded() = everyButton("fold701", 701, 841)
    @Test @Config(qualifiers = "w852dp-h883dp-port-xhdpi") fun everyButtonOnTheRealFold() = everyButton("fold852", 852, 883)
    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi") fun everyButtonOnASmallPhoneWithBigLetters() { everyButton("klein", 640, 360); play.press(Tile.WAKE); RuntimeEnvironment.setFontScale(1.5f); ui.activityRule.scenario.recreate(); tick(); everyButtonAgain() }
    /** Dieselben Seiten noch einmal mit grosser Schrift; die Begrüssung kommt nach dem Neustart nicht wieder. */
    private fun everyButtonAgain() {
        assertEquals(Phase.BUILD, play.phase); if (play.idea == null) tap("Idee"); whole("Grosse Schrift, Wunsch", 19); shot("klein-gross-2"); tap("Farbe"); whole("Grosse Schrift, Farben", 27); shot("klein-gross-3"); tap("Pause"); whole("Grosse Schrift, Menü", 5); shot("klein-gross-4")
        tap("Fertig für heute"); tick(3000); whole("Grosse Schrift, Nacht", 2); shot("klein-gross-6")
    }

    // --- Das Regal, wo es gerade noch hineinpasst ---

    private fun wholeShelf() {
        tap("Los"); val all = listOf("Farbe") + Kind.entries.map { it.spoken.removeSuffix(".") } + "Wegnehmen"; assertEquals(12, all.size)
        for (name in all) { val b = node(name).fetchSemanticsNode().box(); assertTrue("$name ist ohne Schieben nicht ganz zu sehen, $b", b.left >= 0 && b.right <= root.width && b.width / density >= 63.9f) }
    }
    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi") fun theWholeShelfOnThePhone() = wholeShelf()
    @Test @Config(qualifiers = "w800dp-h1280dp-port-mdpi") fun theWholeShelfOnTheUprightTablet() = wholeShelf()

    // --- Das Regal, wo es nicht ganz hineinpasst ---

    /** Schiebt das Regal mit dem Finger, bis das Fach vor dem Greifhaken ganz zu sehen ist. */
    private fun swipeTo(name: String) {
        val end = node("Wegnehmen").fetchSemanticsNode().box().left
        var n = 0; while (n++ < 9 && node(name).fetchSemanticsNode().box().right > end) { val y = node(name).fetchSemanticsNode().box().center.y; ui.onNode(isRoot()).performTouchInput { down(Offset(width * .8f, y)); repeat(6) { moveBy(Offset(-width * .1f, 0f), 30) }; up() }; tick(800) }
        assertTrue("$name ist zu erreichen", node(name).fetchSemanticsNode().box().right <= end + 1); assertEquals("Geschoben ist nicht gewählt", Kind.STONE to false, play.kind to play.taking)
    }

    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi") fun theLastPieceIsReachedByScrollingAndTheHookStays() {
        tap("Los"); tapField(4); assertEquals(1, play.town.pieces.size); val hook = node("Wegnehmen").fetchSemanticsNode().boundsInRoot; assertTrue("$hook", hook.width / density >= 64 && hook.right <= root.width); swipeTo("Ein Schiff"); assertEquals(hook, node("Wegnehmen").fetchSemanticsNode().boundsInRoot); tap("Wegnehmen"); assertTrue(play.taking); tapField(4); assertEquals(0, play.town.pieces.size)
    }
    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi") fun swipingTheShelfChoosesNothing() {
        ShadowTextToSpeech.addLanguageAvailability(java.util.Locale.GERMANY); val tts = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()); tts.onInitListener.onInit(android.speech.tts.TextToSpeech.SUCCESS); tick(); tick()
        tap("Los"); val before = node("Eine Brücke").fetchSemanticsNode().positionInRoot.x; assertEquals("Was möchtest du heute bauen?", tts.lastSpokenText)
        val bridge = node("Eine Brücke"); bridge.performTouchInput { down(center); moveBy(Offset(-30f, 0f)); repeat(3) { moveBy(Offset(-40f, 0f)) } }; tick(); bridge.performTouchInput { up() }; tick(500)
        assertTrue("Das Regal ist mitgegangen", node("Eine Brücke").fetchSemanticsNode().positionInRoot.x < before - 50); assertEquals(Kind.STONE, play.kind); assertEquals(1, play.trayAt); assertEquals("Und niemand sagt etwas", "Was möchtest du heute bauen?", tts.lastSpokenText)
        tap("Eine Brücke"); assertEquals("Ein Tipp wählt weiterhin", Kind.BRIDGE, play.kind)
    }
    /** Alles voll: Der leuchtende Greifhaken ist die einzige Hilfe, also muss er zu sehen sein. */
    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi") fun theGlowingHookComesIntoView() {
        val side = (40 * density).toInt()
        val insets = WindowInsets.Builder().setInsets(WindowInsets.Type.displayCutout(), Insets.of(side, 0, 0, 0)).build()
        ui.runOnUiThread { val v = ui.activity.findViewById<View>(android.R.id.content); v.setOnApplyWindowInsetsListener { _, _ -> insets }; v.requestApplyInsets() }; tick(500); ui.waitForIdle(); tick(500)
        tap("Los"); assertTrue("Die Knöpfe weichen der Kamera aus", node("Pause").fetchSemanticsNode().positionInRoot.x >= side); ui.runOnUiThread { repeat(COLS * ROWS + 1) { play.touch(it % COLS, 0) } }; assertTrue(play.full); tick(1500)
        val b = node("Wegnehmen").fetchSemanticsNode().boundsInRoot; assertTrue("$b", b.width / density >= 60 && b.right <= root.width && b.left >= side); shot("klein-voll")
    }

    // --- Das Fenster ändert sich, während gespielt wird ---

    private fun window(w: Int, h: Int) { ui.runOnUiThread { val v: View = ui.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0); v.layoutParams = v.layoutParams.also { it.width = (w * density).toInt(); it.height = (h * density).toInt() } }; tick(); tick(); assertEquals((w * density).toInt(), root.width) }

    @Test @Config(qualifiers = "w900dp-h960dp-port-mdpi") fun foldingWhileBuildingKeepsTheTown() {
        window(892, 411); tap("Los"); tapField(2); tapField(9); val same = play; val built = play.town.pieces
        for ((w, h) in listOf(852 to 883, 480 to 800, 892 to 411)) {
            window(w, h); assertSame(same, play); assertEquals(Phase.BUILD, play.phase); assertEquals(built, play.town.pieces)
            tapField(6); assertEquals("Der Finger trifft auf $w x $h die richtige Spalte", listOf(6), (play.town.pieces - built.toSet()).map { it.x }); tap("Rückgängig"); assertEquals(built, play.town.pieces)
        }
    }
    /** Beim Aufklappen verliert das Bild den Finger. Das Vorbild darf dann nicht hängen bleiben. */
    @Test @Config(qualifiers = "w900dp-h960dp-port-mdpi") fun aLostFingerLeavesNoFrame() {
        window(892, 411); tap("Los"); node("Hafen").performTouchInput { down(Offset(width * .3f, height * .5f)) }; tick(); assertTrue(play.hover)
        window(852, 883); assertFalse("Kein Rahmen bleibt stehen", play.hover); node("Hafen").performTouchInput { up() }; tick(); assertFalse(play.hover); assertTrue(play.town.pieces.isEmpty()); tapField(6); assertEquals(listOf(6), play.town.pieces.map { it.x })
    }

    private companion object { val MENU = setOf("Weiterbauen", "Fertig für heute", "Wellen an", "Wellen aus", "Neu anfangen", "Alte Stadt") }
}
