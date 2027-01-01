package app.meinplayer.klotzhafen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Insets
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Wegnehmen mit dem Finger eines Kindes: Er rollt, rutscht, tippt doppelt und trifft knapp daneben. Weg geht trotzdem nur, was gemeint war. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi")
class HookTest {
    @get:Rule(order = -1) val device = object : org.junit.rules.ExternalResource() { override fun before() { app.meinplayer.spiel.Takes.folder = java.io.File("gibt-es-nicht") }; override fun after() { app.meinplayer.spiel.Takes.folder = null } }
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val play get() = ui.activity.play
    private val d get() = ui.activity.resources.displayMetrics.density
    private val root get() = ui.onNode(isRoot()).fetchSemanticsNode().size
    private fun tick(ms: Long = 100) { ui.mainClock.advanceTimeBy(ms); shadowOf(android.os.Looper.getMainLooper()).idle() }
    private fun tap(name: String) { ui.onNodeWithContentDescription(name).performClick(); tick() }
    private fun shot(name: String) = ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/$name.png")
    @Before fun ruhig() { ui.mainClock.autoAdvance = false; tick() }

    /** Der ganze Knopf, auch wo ihn der Rand oder das Regal abschneidet. */
    private fun box(name: String) = ui.onNodeWithContentDescription(name).fetchSemanticsNode().let { Rect(it.positionInRoot, Size(it.size.width.toFloat(), it.size.height.toFloat())) }
    private fun seen(name: String) = ui.onNodeWithContentDescription(name).fetchSemanticsNode().boundsInRoot
    private val tray get() = (if (root.height / d < 420) 72 else 92) * d
    private val at get() = Layout(root.width.toFloat(), root.height.toFloat(), tray, d, 6 * d)
    /** Mitten auf den Platz in dieser Spalte und Etage; -1 ist das Wasser davor. */
    private fun spot(col: Int, row: Int) = at.let { Offset(it.left + (col + .5f) * it.cw, if (row < 0) it.sea else it.base - (row + .5f) * it.ch) }
    private fun finger(from: Offset, to: Offset = from, end: Offset = to) { val way = listOf(from, to, end); ui.onNode(isRoot()).performTouchInput { down(way[0]); for (i in 1 until way.size) for (n in 1..4) moveTo(way[i - 1] + (way[i] - way[i - 1]) * (n / 4f), 20); up() }; tick() }
    private fun twice(a: Offset, b: Offset, gap: Long) { tick(400); ui.onNode(isRoot()).performTouchInput { down(a); advanceEventTime(60); up(); advanceEventTime(gap); down(b); advanceEventTime(60); up() }; tick() }

    /** Stein, Fenster und Dach in den Spalten 4 und 5, ein Turm aus sechs Steinen ganz rechts, ein Schiff vor den Spalten 12 und 13. Alles steht schon still, und kein Wunsch liegt davor. */
    private fun town(take: Boolean = true) {
        tap("Los"); ui.runOnUiThread { for (c in 4..5) for (k in listOf(Kind.STONE, Kind.WINDOW, Kind.ROOF)) put(k, c); repeat(ROWS) { put(Kind.STONE, 13) }; put(Kind.BOAT, 12); repeat(300) { play.step() }; if (play.idea != null) play.press(Top.SKIP); if (take) play.choose(TAKE) else play.choose(1) }; tick()
    }
    private fun put(k: Kind, col: Int) { play.choose(k.ordinal + 1); play.touch(col, 0) }
    /** Was bei [act] verschwindet und was dazukommt. */
    private fun change(act: () -> Unit): Pair<List<String>, Int> { val was = play.town.pieces; act(); val now = play.town.pieces; return was.filter { q -> now.none { it.id == q.id } }.map { "${it.kind} ${it.x}/${it.y}" } to now.count { q -> was.none { it.id == q.id } } }
    private val nothing = emptyList<String>() to 0

    // --- Der Greifhaken ist immer ganz zu sehen ---

    private fun camera(left: Int, right: Int) { val i = WindowInsets.Builder().setInsets(WindowInsets.Type.displayCutout(), Insets.of((left * d).toInt(), 0, (right * d).toInt(), 0)).build(); ui.runOnUiThread { val v = ui.activity.findViewById<View>(android.R.id.content); v.setOnApplyWindowInsetsListener { _, _ -> i }; v.requestApplyInsets() }; tick(500); ui.waitForIdle(); tick(500) }
    private fun hookIsWhole(where: String) { val b = box("Wegnehmen"); assertEquals("$where: Der Greifhaken ist abgeschnitten", b, seen("Wegnehmen")); assertTrue("$where: $b", b.left >= 0 && b.right <= root.width && b.width / d >= 63.9f) }

    private fun besideTheCamera(name: String, left: Int, right: Int) {
        camera(left, right); tap("Los"); hookIsWhole(name); shot("haken-$name")
        // Neben dem Regal, im Streifen der Kamera: Wer dort landet, baut nichts.
        val y = root.height - tray / 2
        for (x in listOf(left * d / 2, root.width - right * d / 2)) if (x > 0 && x < root.width) assertEquals(name, nothing, change { finger(Offset(x, y)) })
        tap("Wegnehmen"); assertTrue(play.taking)
    }
    @Test @Config(qualifiers = "w851dp-h393dp-land-420dpi") fun cameraOnTheLeft() { besideTheCamera("kamera-links", 45, 0); for (n in listOf("Farbe") + Kind.entries.map { it.spoken.removeSuffix(".") }) assertEquals("$n ist ganz zu sehen", box(n), seen(n)) }
    @Test @Config(qualifiers = "w851dp-h393dp-land-420dpi") fun cameraOnTheRight() = besideTheCamera("kamera-rechts", 0, 45)
    /** Hier passen neben der Kamera nicht mehr alle Fächer hinein. */
    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi") fun cameraOnASmallerPhone() = besideTheCamera("kamera-klein", 30, 0)

    private fun narrow(name: String) {
        tap("Los"); hookIsWhole(name); val loose = (listOf("Farbe") + Kind.entries.map { it.spoken.removeSuffix(".") }).count { seen(it).width in box(it).width * .3f..box(it).width * .7f }; assertEquals("$name: Ein halbes Fach zeigt, dass es weitergeht", 1, loose); shot("haken-$name")
        // Auch nach der Nacht, wenn das Regal wieder am Anfang steht.
        tap("Wegnehmen"); tap("Pause"); tap("Fertig für heute"); tick(2000); tap("Weiterbauen"); assertTrue(play.taking); hookIsWhole("$name am Morgen")
    }
    @Test @Config(qualifiers = "w437dp-h852dp-port-390dpi") fun halfAFold() = narrow("halber-fold")
    @Test @Config(qualifiers = "w475dp-h600dp-port-213dpi") fun halfATablet() = narrow("halbes-tablet")
    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi") fun smallPhone() = narrow("kleines-handy")

    // --- Den Greifhaken nehmen ---

    private fun pulled() {
        town(take = false); assertEquals("Genau das Fenster unter dem Finger", listOf("WINDOW 4/1") to 0, change { finger(box("Wegnehmen").center, spot(4, 1)) }); assertTrue(play.taking); tap("Rückgängig")
        assertEquals("Zurück ins Regal heisst: doch nicht", nothing, change { finger(box("Wegnehmen").center, spot(4, 1), box("Ein Kran").center) })
    }
    @Test fun theHookCanBePulledOntoAPiece() = pulled()
    @Test @Config(qualifiers = "w851dp-h393dp-land-420dpi") fun theHookCanBePulledOnThePhone() = pulled()

    /** Gleich über dem Regal liegen die Schiffe. Rollt der Finger beim Antippen hinauf, ist der Greifhaken gewählt und noch kein Schiff weg. */
    private fun rolled() {
        town(take = false); val b = box("Wegnehmen"); val edge = root.height - tray
        for (up in listOf(2, 6, 10, 16, 24)) { ui.runOnUiThread { play.choose(1) }; tick(); assertEquals("$up dp", nothing, change { finger(b.topCenter + Offset(0f, 10 * d), Offset(b.center.x, edge - up * d)) }); assertTrue("$up dp über dem Rand ist er gewählt", play.taking) }
    }
    @Test fun aRollingFingerOnlyTakesTheHook() = rolled()
    @Test @Config(qualifiers = "w851dp-h393dp-land-420dpi") fun aRollingFingerOnThePhone() = rolled()

    @Test fun slippingALittleStillChooses() {
        tap("Los"); val b = box("Wegnehmen"); finger(b.center, Offset(b.right + 12 * d, b.center.y)); assertTrue("12 dp daneben", play.taking)
        val w = box("Ein Fenster"); finger(w.center, Offset(w.left - 12 * d, w.center.y)); assertEquals("Es zählt, wo er aufgesetzt hat", Kind.WINDOW, play.kind); assertFalse(play.taking)
        val r = box("Ein Dach"); finger(r.center, Offset(r.right + 24 * d, r.center.y)); assertEquals("Weiter weg heisst: doch nicht", Kind.WINDOW, play.kind)
    }

    // --- Man sieht, dass er gewählt ist ---

    private fun Int.red() = android.graphics.Color.red(this) - android.graphics.Color.blue(this)
    @Test fun theShelfTurnsSoftlyRed() {
        fun corner(): Int { val v = ui.activity.findViewById<View>(android.R.id.content); val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); ui.runOnUiThread { v.draw(Canvas(b)) }; return b.getPixel(root.width / 2, (root.height - tray + 2 * d).toInt()) }
        town(take = false); val high = box("Wegnehmen"); assertTrue("Sonst ist es blau", corner().red() < 0); tap("Wegnehmen"); assertTrue("Jetzt ist es rot", corner().red() > 20); assertEquals("Nichts verschiebt sich", high, box("Wegnehmen")); shot("haken-regal-tag")
        ui.runOnUiThread { repeat(DAY + FADE) { play.step() } }; tick(); assertTrue(play.life.dark > .8f); assertTrue("Auch am Abend", corner().red() > 20); shot("haken-regal-abend"); tap("Ein Baustein"); assertTrue(corner().red() < 0)
    }
    @Test fun aNewTownBeginsWithBuilding() { town(); tap("Pause"); tap("Neu anfangen"); assertFalse(play.taking); assertTrue("Die Hand lädt ein", play.inviting); assertEquals(1, change { finger(spot(5, 0)) }.second) }

    // --- Weg geht, was gemeint war ---

    private fun drifted() {
        town(); val a = spot(4, 1)
        assertEquals("Ein wenig gerutscht", listOf("WINDOW 4/1") to 0, change { finger(a, Offset(a.x, a.y - 22 * d)) }); tap("Rückgängig")
        val right = Offset(at.left + 4.9f * at.cw, a.y); assertEquals("Auch über die Kante", listOf("WINDOW 4/1") to 0, change { finger(right, right + Offset(20 * d, 0f)) }); tap("Rückgängig")
        assertEquals("Weiter geschoben meint den nächsten", listOf("WINDOW 5/1") to 0, change { finger(a, spot(5, 1)) }); tap("Rückgängig"); assertEquals("und auch wieder zurück", listOf("WINDOW 4/1") to 0, change { finger(a, spot(5, 1), a) })
    }
    @Test fun thePieceUnderTheFirstTouchIsMeant() = drifted()
    @Test @Config(qualifiers = "w851dp-h393dp-land-420dpi") fun thePieceUnderTheFirstTouchOnThePhone() = drifted()
    /** Beim Bauen zählt wie immer, wo der Finger loslässt. */
    @Test fun buildingFollowsTheFingerAtOnce() { town(take = false); val edge = Offset(at.left + 7.9f * at.cw, spot(7, 2).y); finger(edge, edge + Offset(20 * d, 0f)); assertEquals(8, play.town.pieces.last().x) }

    @Test fun aDoubleTapTakesOnePiece() {
        town(); val a = spot(4, 0)
        for (gap in listOf(60L, 120L, 200L, 280L)) { assertEquals("$gap ms", listOf("STONE 4/0") to 0, change { twice(a, a + Offset(6 * d, 4 * d), gap) }); tap("Rückgängig"); assertEquals("Einmal zurück, und alles ist wieder da", 3, play.town.heights[4]) }
        assertEquals("Wer langsamer tippt, räumt auf", 2, change { twice(a, a, 400) }.first.size); ui.runOnUiThread { repeat(2) { play.undo() } }
        assertEquals("An einer anderen Stelle zählt auch der schnelle Tipp", 2, change { twice(a, spot(5, 0), 100) }.first.size); ui.runOnUiThread { repeat(2) { play.undo() }; play.choose(1) }; tick()
        assertEquals("Beim Bauen zählt jeder Tipp", 2, change { twice(spot(8, 1), spot(8, 1), 100) }.second)
    }

    @Test fun aBounceAfterPullingTheHookTakesNoSecondPiece() {
        town(take = false); val b = box("Wegnehmen").center; val a = spot(4, 1); tick(400)
        assertEquals(listOf("WINDOW 4/1") to 0, change { ui.onNode(isRoot()).performTouchInput { down(b); for (n in 1..4) moveTo(b + (a - b) * (n / 4f), 20); up(); advanceEventTime(90); down(a); advanceEventTime(40); up() }; tick() })
    }
    /** Liegt noch ein Finger im Hafen, während die andere Hand im Regal wählt, gehört er nicht zum neuen Griff. */
    @Test fun aRestingFingerDoesNothingWhenTheHookChanges() {
        town(take = false)
        for (slot in listOf(TAKE, 1)) assertEquals("Fach $slot", nothing, change { ui.onNode(isRoot()).performTouchInput { down(spot(4, 1)) }; tick(); ui.runOnUiThread { play.choose(slot) }; tick(); ui.onNode(isRoot()).performTouchInput { moveBy(Offset(2f, 2f)); up() }; tick() })
        assertFalse(play.hover); ui.runOnUiThread { play.choose(TAKE) }; tick(); assertEquals(listOf("WINDOW 4/1") to 0, change { finger(spot(4, 1)) })
    }

    // --- Knapp neben dem Pfeil ---

    private fun besideTheArrow() {
        town(); val a = box("Rückgängig"); val kiro = box("Kiro läuft"); val around = listOf(Offset(a.left - 10 * d, a.center.y), Offset(a.center.x, a.bottom + 10 * d), Offset(a.left - 8 * d, a.bottom + 8 * d), Offset(kiro.right + 4 * d, kiro.center.y))
        for (take in listOf(true, false)) { ui.runOnUiThread { play.choose(if (take) TAKE else 1) }; tick(); for (p in around) assertEquals("Greifhaken $take, bei $p", nothing, change { finger(p) }) }
        // Der oberste Stein des Turms steht wirklich so hoch und lässt sich weiterhin nehmen; aus dem Himmel weiter unten meint man wie immer den obersten.
        ui.runOnUiThread { play.choose(TAKE) }; tick(); val top = spot(13, ROWS - 1); if (top.y > kiro.bottom + d) assertEquals(listOf("STONE 13/5") to 0, change { finger(top) })
        val low = spot(4, 3).let { if (it.y > 104 * d) it else Offset(it.x, 104 * d) }; assertEquals(listOf("ROOF 4/2") to 0, change { finger(low) })
        // Fern von den Knöpfen baut man auch ganz oben im Himmel.
        ui.runOnUiThread { play.choose(1) }; tick(); if (root.width / d > 700) assertEquals(1, change { finger(Offset(root.width * .45f, 40 * d)) }.second)
    }
    @Test fun aNearMissOfTheArrowHurtsNothing() = besideTheArrow()
    @Test @Config(qualifiers = "w851dp-h393dp-land-420dpi") fun aNearMissOnThePhone() = besideTheArrow()
    @Test @Config(qualifiers = "w437dp-h852dp-port-390dpi") fun aNearMissOnHalfAFold() = besideTheArrow()
    /** Auf dem Handy reicht ein Turm bis neben die Knöpfe. Ganz oben lässt er sich trotzdem weiterbauen. */
    @Test @Config(qualifiers = "w851dp-h393dp-land-420dpi") fun aHighTowerBesideTheButtonsStillGrows() {
        tap("Los"); ui.runOnUiThread { for (c in listOf(0, 13)) repeat(4) { put(Kind.STONE, c) }; repeat(60) { play.step() }; if (play.idea != null) play.press(Top.SKIP); play.choose(1) }; tick()
        for (c in listOf(0, 13)) { val p = spot(c, 4); assertEquals("Spalte $c, zu hoch aufgesetzt", 1, change { finger(Offset(p.x, p.y - 20 * d)) }.second); assertTrue(spot(c, 5).y < 102 * d); assertEquals("Spalte $c, sechste Etage", 1, change { finger(spot(c, 5)) }.second); assertEquals(6, play.town.heights[c]) }
    }

    // --- Ein Schiff unterwegs ---

    /** Ein neues Schiff braucht drei Sekunden bis zum Hafen. Der Greifhaken findet es dort, wo man es sieht. */
    @Test fun aSailingBoatIsTakenWhereItIsSeen() {
        tap("Los"); ui.runOnUiThread { put(Kind.STONE, 6); put(Kind.BOAT, 5); play.choose(TAKE); repeat(60) { play.step() } }; tick(16); val b = play.life.blocks.first { it.piece.kind == Kind.BOAT }; val x = play.life.x(b); assertTrue("Es ist noch unterwegs: $x", x > 0 && x < 3.5f)
        val p = Offset(at.left + (x + 1) * at.cw, at.sea); ui.onNode(isRoot()).performTouchInput { down(p) }; tick(16); assertEquals(Kind.BOAT, play.target?.kind); shot("haken-schiff"); assertEquals(listOf("BOAT 5/0") to 0, change { ui.onNode(isRoot()).performTouchInput { up() }; tick() })
    }

    // --- Mit der Fernbedienung ---

    private fun key(code: Int, held: Int = 0) { ui.runOnUiThread { for (r in 0..held) ui.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, r)); ui.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }; tick() }
    /** Vom Farbtopf ist es ein Druck nach links bis zum Greifhaken und einer zurück. Eine gehaltene Taste bleibt dagegen an jedem Ende stehen. */
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun theShelfGoesRoundForANewPressOnly() {
        val left = KeyEvent.KEYCODE_DPAD_LEFT; val right = KeyEvent.KEYCODE_DPAD_RIGHT
        key(KeyEvent.KEYCODE_DPAD_CENTER); key(KeyEvent.KEYCODE_DPAD_DOWN); key(right, 4); val kind = play.kind; assertEquals(Kind.ROOF, kind); key(left, 40); assertEquals("Gehalten", POT, play.trayAt); assertFalse(play.taking)
        key(left); assertEquals("Neu gedrückt", TAKE, play.trayAt); assertTrue(play.taking); key(right); assertEquals(POT, play.trayAt); assertFalse(play.taking); assertEquals("Der Stein von vorher", kind, play.kind)
        key(left, 40); assertEquals("Nach dem Sprung bleibt eine gehaltene Taste stehen", TAKE, play.trayAt); key(right); key(right, 40); assertEquals("Nach rechts auch", TAKE, play.trayAt)
    }
}
