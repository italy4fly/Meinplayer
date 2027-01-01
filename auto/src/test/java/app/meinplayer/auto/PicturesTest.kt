package app.meinplayer.auto

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.draht.Area
import app.meinplayer.draht.Channels
import app.meinplayer.draht.Episodes
import app.meinplayer.draht.FakeHost
import app.meinplayer.draht.Hitch
import app.meinplayer.draht.Home
import app.meinplayer.draht.Host
import app.meinplayer.draht.Item
import app.meinplayer.draht.No
import app.meinplayer.draht.Phase
import app.meinplayer.draht.Row
import app.meinplayer.draht.Rows
import app.meinplayer.draht.Who
import app.meinplayer.draht.Why
import app.meinplayer.draht.Wish
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Random

/** Bilder aller Seiten in den Grössen der Autos und auf dem Handy: auto/build/outputs/roborazzi. Zu jedem Bild wird auch gemessen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PicturesTest {
    @get:Rule val ui = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<CarApp>()
    private var still = BitmapFactory.decodeStream(javaClass.getResourceAsStream("/filmbild.jpg")).asImageBitmap()
    private val fake = FakeHost()
    private val reel = FakeFilm()
    private var now = 1_000_000L
    private val lock = SpeedLock { now }
    private val info = mutableStateOf(Info("Android Auto und GPS"))
    private lateinit var session: Session
    private lateinit var size: String
    /** Alle Plakate und das Filmbild fast weiss: der schwerste Fall für Schrift und Balken. */
    private var pale = false

    /** Gemalte Plakate und Logos, damit die Seiten so aussehen wie im Alltag. Jedes fünfte fehlt, wie beim Anbieter. */
    private fun poster(key: String): ParcelFileDescriptor? {
        val n = key.hashCode(); if (n.mod(5) == 4 && !pale) return null
        if (pale) { val f = File.createTempFile("bild", ".png"); f.outputStream().use { Bitmap.createBitmap(300, 450, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }.compress(Bitmap.CompressFormat.PNG, 100, it) }; return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).also { f.delete() } }
        val r = Random(n.toLong()); val logo = key.startsWith("live"); val (w, h) = if (logo) 200 to 120 else 300 to 450
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun color(v: Float) = android.graphics.Color.HSVToColor(floatArrayOf(r.nextInt(360).toFloat(), .55f, v))
        if (!logo) { p.shader = LinearGradient(0f, 0f, w * .4f, h * 1f, color(.75f), color(.2f), Shader.TileMode.CLAMP); c.drawPaint(p); p.shader = null }
        repeat(if (logo) 1 else 3) { p.color = color(.8f); p.alpha = if (logo) 255 else 120; c.drawCircle(if (logo) w / 2f else r.nextInt(w).toFloat(), if (logo) h / 2f else r.nextInt(h).toFloat(), h * if (logo) .45f else .22f, p) }
        val f = File.createTempFile("bild", ".png"); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).also { f.delete() }
    }
    private val far = object : Host by fake {
        override fun picture(key: String, width: Int) = poster(key)
        override fun channels(group: String?, from: Int) = fake.channels(group, from).let { a -> a.copy(channels = a.channels.map { it.copy(picture = true) }) }
    }

    private fun show(name: String, link: Link = FakeLink(far)) {
        size = name; session = Session(reel, lock, app.store, link, app.scope, Dispatchers.Unconfined)
        link.hold(session); session.front = true
        ui.setContent { CarScreen(session, info.value) { Image(still, null, Modifier.fillMaxSize(), contentScale = if (session.fill) ContentScale.Crop else ContentScale.Fit) } }
    }
    private fun act(what: Session.() -> Unit) { ui.runOnIdle { session.what() }; ui.waitForIdle() }
    private fun shot(name: String, measured: Boolean = true) { ui.waitForIdle(); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/auto-$size-$name.png"); if (measured) measure(name) }

    /**
     * Alles zum Antippen, das ganz zu sehen ist: mindestens 80 dp, dazwischen mindestens 12 dp in Listen und sonst 16 dp, nichts am Rand abgeschnitten, keine Schrift unter 24 sp.
     * Was an einer Kante angeschnitten ist, gehört zu einer rollenden Liste.
     */
    private fun measure(name: String) {
        val root = ui.onNode(isRoot()).fetchSemanticsNode(); val d = root.layoutInfo.density.density; val all = root.boundsInRoot
        val nodes = ui.onAllNodes(hasClickAction() or androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).fetchSemanticsNodes().filter { it.config.getOrNull(SemanticsActions.OnClick)?.label != "Knöpfe zeigen oder ausblenden" }
        val whole = nodes.filter { it.boundsInRoot.width >= it.size.width - 1 && it.boundsInRoot.height >= it.size.height - 1 }
        for (n in whole) { val b = n.boundsInRoot; val who = "$size $name ${n.config.getOrNull(SemanticsProperties.Text) ?: n.config.getOrNull(SemanticsProperties.ContentDescription)}: ${b.width / d} × ${b.height / d} dp bei $b"
            assertTrue(who, b.width / d >= 79.5f && b.height / d >= 79.5f); assertTrue("Am Rand: $who", b.left / d >= 23 && all.right - b.right >= 23 * d && b.top / d >= 23) }
        for (a in whole) for (b in whole) if (a.id < b.id) { val x = maxOf(a.boundsInRoot.left - b.boundsInRoot.right, b.boundsInRoot.left - a.boundsInRoot.right) / d; val y = maxOf(a.boundsInRoot.top - b.boundsInRoot.bottom, b.boundsInRoot.top - a.boundsInRoot.bottom) / d; assertTrue("$size $name zu nah: ${a.boundsInRoot} ${b.boundsInRoot}", maxOf(x, y) >= 11.5f) }
        ui.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().forEach { n ->
            val got = mutableListOf<androidx.compose.ui.text.TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action!!(got); val t = got.first().layoutInput
            assertTrue("$size $name zu klein: ${t.text}", t.style.fontSize.value >= 24f)
        }
    }
    private fun picture(name: String) = BitmapFactory.decodeFile("${System.getProperty("bilder")}/auto-$size-$name.png")!!
    /** Jede Schrift auf dem eben gemachten Bild gegen ihren Grund: mindestens 4,5 zu 1. */
    private fun readable(name: String) {
        val b = picture(name); var seen = 0; val d = ui.onNode(isRoot()).fetchSemanticsNode().layoutInfo.density.density
        ui.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().forEach { n ->
            val got = mutableListOf<androidx.compose.ui.text.TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action!!(got); val t = got.first().layoutInput; val at = n.boundsInRoot; if (at.height < n.size.height - 1 || t.style.color.alpha < 1f) return@forEach
            seen++
            // Gleich links davon; bei umbrochener, mittiger Schrift knapp darin, denn dort reicht ihr Feld bis an die Rundung des Knopfs.
            val x = (at.left + d * if (got.first().lineCount > 1 && "\n" !in t.text.text && t.style.textAlign == androidx.compose.ui.text.style.TextAlign.Center) 4 else -2).toInt().coerceAtLeast(0)
            for (y in at.top.toInt() until at.bottom.toInt().coerceAtMost(b.height)) { val c = contrast(t.style.color, androidx.compose.ui.graphics.Color(b.getPixel(x, y))); assertTrue("$size $name ${t.text}: $c zu 1 bei $x $y", c >= 4.5f) }
        }
        assertTrue("$seen", seen > 0)
    }
    /** Nicht mit Punkten abgekürzt. */
    private fun whole(text: String) = ui.onAllNodes(hasText(text) and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().forEach { n ->
        val got = mutableListOf<androidx.compose.ui.text.TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action!!(got); val t = got.first(); assertTrue("$size: $text", (0 until t.lineCount).none(t::isLineEllipsized))
    }
    private fun tap(text: String) { ui.onNode(hasText(text) and hasClickAction()).performClick(); ui.waitForIdle() }

    /** Ein Gang durch alle Seiten. */
    private fun tour(name: String) {
        show(name); shot("01-start")
        tap("Serien"); shot("02-serien"); act { open(Item("series:7", "Dunkle Wasser")) }; shot("03-serie"); act { home() }
        tap("Filme"); shot("04-filme"); act { open(Item("movie:55", "Der lange Weg nach Hause")) }; shot("05-film-angefangen"); act { open(Item("movie:51", "Gipfel 51")) }; shot("06-film"); act { home() }
        tap("Live-TV"); shot("07-live"); act { lists.channels("all") }; shot("08-live-alle"); act { start(lists.channels.value!!.channels[0]) }; shot("09-sender-laeuft"); buttons("Voriger\nSender", "Pause", "Nächster\nSender", "Beenden"); act { quit(); home() }
        tap("Auf dem Handy"); shot("10-auf-dem-handy"); act { home() }
        tap("Weiterschauen"); act { reel.durationMs = 6_720_000; reel.positionMs = 2_530_000 }; idle(600); shot("11-folge-laeuft"); buttons("−10 s", "Pause", "+10 s", "Nächste", "Beenden")
        tap("Ausfüllen"); assertTrue(session.fill); tap("Pause"); shot("12-pause-ausgefuellt"); tap("Weiter"); act { reel.loading = true }; shot("13-laedt"); act { reel.loading = false; reel.finish() }; shot("14-folge-zu-ende"); act { back() }
        act { openWho() }; shot("15-wer-schaut"); act { home() }
        act { speed(20f) }; ui.runOnIdle { info.value = Info(signal = true) }; ui.onNodeWithText("Sperre aufheben").assertIsNotEnabled(); shot("16-gesperrt")
        ui.runOnIdle { repeat(7) { now += 1_000; lock.speed(0f) }; info.value = Info(signal = true, mayRelease = lock.mayRelease) }; tap("Sperre aufheben"); assertEquals(Page.START, session.page)
    }
    /** Die Knöpfe im Film: 96 dp hoch, 24 dp auseinander, ganz im Bild. */
    private fun buttons(vararg names: String) {
        val d = ui.onNode(isRoot()).fetchSemanticsNode().layoutInfo.density.density; val b = names.map { ui.onNode(hasText(it) and hasClickAction()).assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
        for (x in b) assertTrue("$x", x.height / d >= 95.5f && x.width / d >= 95.5f); b.zipWithNext { l, r -> assertTrue("$l $r", (r.left - l.right) / d >= 23.5f || (r.top - l.bottom) / d >= 23.5f) }
    }

    // Die Anzeige im Karoq, wie sie sich gemeldet hat: 784 × 445 px bei 148 dpi.
    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun karoq() = tour("784x445")
    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi", fontScale = 1.8f) fun karoqWithHugePhoneFont() = tour("784x445-schrift18")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun small() = tour("800x480")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi", fontScale = 1.8f) fun smallWithHugePhoneFont() = tour("800x480-schrift18")
    @Test @Config(qualifiers = "w1548dp-h583dp-land-mdpi") fun wide() = tour("1548x583")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun ultraWide() = tour("1920x720")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun normal() = tour("1280x720")
    // Dichter gemeldete Anzeigen haben weniger Platz; hochkant ist eine der Grössen, die Google zu prüfen verlangt.
    @Test @Config(qualifiers = "w1032dp-h389dp-land-hdpi") fun wideAndDense() = tour("1548x583-240")
    @Test @Config(qualifiers = "w1920dp-h484dp-land-mdpi") fun strip() = tour("1920x484")
    @Test @Config(qualifiers = "w521dp-h960dp-port-xhdpi") fun portrait() = tour("1042x1920-320")

    /** Was nicht jeden Tag vorkommt, im Karoq. */
    private fun here(link: Link = FakeLink(far)) = show("784x445", link)

    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun emptyPages() {
        fake.home = Home(Phase.READY, who = fake.adult, series = true, movies = true, live = true, phone = false); fake.rows = { Rows(text = "Hier gibt es noch nichts.") }; fake.channelCount = 0
        val none = object : Host by far { override fun channels(group: String?, from: Int) = Channels(text = "Dein Anbieter liefert keine Sender."); override fun episodes(series: Int, season: Int, from: Int, phone: Boolean) = Episodes(text = "Das gibt es hier nicht.") }
        here(FakeLink(none)); shot("20-leer-start"); ui.onNodeWithText("Auf dem Handy").assertDoesNotExist(); act { open(Area.SERIES) }; shot("21-leer-serien"); act { home(); openLive() }; shot("22-leer-live"); act { home(); open(Item("series:7")) }; shot("23-leer-serie"); act { home(); openWho() }; shot("24-kein-kinderprofil")
    }

    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun longTitles() {
        val long = "Die ganz und gar unglaubliche Geschichte vom Donaudampfschifffahrtskapitän und seinen siebzehn Nachbarinnen (2019) [Teil 2]"
        fun Item.long() = copy(title = long, line = "S12 F118 · noch 1 Std. 23 Min.")
        fake.home = fake.home.copy(who = Who("p1", "Maximilian-Alexander der Grosse", color = 4), resume = fake.home.resume.map { it.long() })
        val talk = object : Host by far {
            override fun rows(area: Area) = Rows(listOf(Row("Weil du „$long“ gesehen hast", fake.rows(area).rows[1].items.map { it.long() })))
            override fun movie(id: Int) = fake.movie(id).let { it.copy(item = it.item.long(), line = "2019 · Abenteuer, Komödie, Drama, Familie, Geschichte, Musik, Romantik · 3 Std. 52 Min.", plot = "$long. ".repeat(6)) }
            override fun episodes(series: Int, season: Int, from: Int, phone: Boolean) = fake.episodes(series, season, from, phone).let { e -> e.copy(item = e.item.long(), episodes = e.episodes.map { it.copy(title = long, number = it.number + 1200) }) }
            override fun channels(group: String?, from: Int) = fake.channels(group, from).let { c -> c.copy(groups = c.groups.map { it.copy(title = "${it.title} Unterhaltung und Dokumentationen") }, channels = c.channels.map { it.copy(name = long, now = it.now!!.copy(title = long), next = it.next!!.copy(title = long)) }) }
            override fun start(wish: Wish) = fake.start(wish).let { s -> s.copy(play = s.play?.copy(title = long, line = long, after = s.play!!.after?.copy(title = long), notice = "Weiter in einer ganz anderen Qualität, die dieser Anbieter gerade hat")) }
        }
        here(FakeLink(talk)); shot("30-lang-start"); act { open(Area.SERIES) }; shot("31-lang-serien"); act { open(Item("series:7")) }; shot("32-lang-serie"); act { open(Item("movie:55")) }; shot("33-lang-film"); act { home(); openLive() }; shot("34-lang-live")
        act { start(lists.channels.value!!.channels[0]) }; shot("35-lang-sender"); act { quit(); home(); start(Item("series:7", long)) }; shot("36-lang-folge"); act { reel.finish() }; shot("37-lang-zu-ende")
        fake.refuse += No(Why.BUSY, "Dein Zugang wird gerade benutzt, vielleicht zu Hause am Fernseher.", phone = true, anyway = true); act { back(); start(Item("series:7", long)) }; shot("38-lang-belegt")
    }

    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun childProfile() {
        here(); act { openWho() }; tap("Mia"); assertEquals(Page.START, session.page); shot("40-kind-start"); ui.onNodeWithText("Live-TV").assertDoesNotExist()
        // Nicht nur der Grund, auch das Glas ist warm.
        val at = ui.onNode(hasText("Serien") and hasClickAction()).fetchSemanticsNode().boundsInRoot; val c = androidx.compose.ui.graphics.Color(picture("40-kind-start").getPixel(at.left.toInt() + 40, at.center.y.toInt())); assertTrue("$c", c.red > c.blue)
        tap("Serien"); shot("45-kind-serien"); act { open(Item("series:7", "Dunkle Wasser")) }; shot("46-kind-serie"); readable("46-kind-serie"); act { home(); start(Item("movie:55", "Der lange Weg nach Hause")); reel.durationMs = 6_720_000; reel.positionMs = 2_530_000 }; idle(600); shot("47-kind-film"); act { quit(); home() }
        act { openWho() }; shot("41-kind-wer"); ui.onAllNodes(hasClickAction()).assertCountEquals(1); act { home() }
        fun refused(no: No, name: String) { fake.refuse += no; act { start(Item("movie:55", "Der lange Weg nach Hause")) }; shot(name); act { home() } }
        refused(No(Why.NOT_ALLOWED, "Das ist hier nicht freigegeben. Frag Mama oder Papa."), "42-kind-nicht-erlaubt"); refused(No(Why.BEDTIME, "Für heute ist Sendeschluss."), "43-kind-sendeschluss")
        fake.refuse += No(Why.BUSY, "Dein Zugang wird gerade benutzt, vielleicht zu Hause am Fernseher.", anyway = true); act { start(Item("movie:55", "Der lange Weg nach Hause")) }; ui.onNodeWithText("Trotzdem versuchen").assertDoesNotExist(); shot("44-kind-belegt")
    }

    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun withoutNet() {
        fake.home = fake.home.copy(online = false, live = false, movies = false, text = "Kein Internet. Das hier liegt auf dem Handy.", resume = fake.home.resume.filter { it.phone }); here(); shot("50-ohne-netz")
          tap("Auf dem Handy"); act { open(Item("series:7", "Dunkle Wasser")) }; shot("52-ohne-netz-serie"); ui.onNodeWithText("Folge 3").assertIsDisplayed(); ui.onNodeWithText("Folge 4").assertDoesNotExist(); act { home() }
      fake.home = Home(Phase.READY, "Kein Internet, und auf dem Handy ist nichts gespeichert.", fake.adult, online = false); act { lists.home() }; shot("51-ohne-netz-nichts-da")
    }

    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun whenItDoesNotWork() {
        here(); val item = Item("movie:55", "Der lange Weg nach Hause")
        fun refused(no: No, name: String, vararg buttons: String) { fake.refuse += no; act { start(item) }; shot(name); for (b in buttons) ui.onNode(hasText(b) and hasClickAction()).assertIsDisplayed(); ui.onAllNodes(hasClickAction()).assertCountEquals(buttons.size + if (no.why == Why.PROFILE) 0 else 1); act { home() } }
        refused(No(Why.BUSY, "Dein Zugang wird gerade benutzt, vielleicht zu Hause am Fernseher.", phone = true, anyway = true), "60-belegt", "Auf dem Handy", "Trotzdem versuchen")
        refused(No(Why.CASTING, "Dein Handy überträgt gerade auf einen Fernseher. Was auf dem Handy liegt, geht trotzdem.", phone = true), "61-uebertraegt", "Auf dem Handy")
        refused(No(Why.PHONE, "Am Handy läuft jetzt etwas anderes."), "62-handy", "Hier weiterschauen"); refused(No(Why.NO_NET, "Kein Internet. Die Stelle ist gemerkt.", phone = true), "63-netz-weg", "Nochmal", "Auf dem Handy")
        refused(No(Why.EXPIRED, "Dein Abo ist abgelaufen. Was auf dem Handy liegt, geht weiterhin.", phone = true), "64-abo", "Auf dem Handy"); refused(No(Why.SERVER, "Der Anbieter antwortet gerade nicht."), "65-anbieter", "Nochmal")
        refused(No(Why.PROFILE, "Am Handy wurde das Profil gewechselt."), "66-profil", "OK"); refused(No(Why.GONE, "Dieser Download ist nicht mehr auf dem Handy."), "67-weg", "Zurück"); refused(No(Why.FORMAT, "Das kann das Handy nicht abspielen."), "68-format", "Zurück")
        fake.refuse += No(Why.GONE, "Dieser Sender läuft gerade nicht."); act { openLive(); start(lists.channels.value!!.channels[1]) }; shot("69-sender-tot"); tap("Andere Sender"); assertEquals(Page.LIVE, session.page)
        fake.refuseAgain.addAll(List(3) { No(Why.NO_NET, "Keine Verbindung. Es geht gleich weiter …", soon = true) }); act { start(lists.channels.value!!.channels[1]); hitch(Hitch.LOST) }; shot("70-verbindung-haengt")
    }

    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun channelsWithoutProgram() { fake.programs = false; here(); act { openLive() }; shot("71-sender-ohne-programm"); act { start(lists.channels.value!!.channels[1]) }; shot("72-sender-ohne-programm-laeuft") }

    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun theOtherAppIsNotReady() {
        val link = FakeLink(far, Tie.MISSING); here(link)
        for (t in Tie.entries.filter { it != Tie.READY && it != Tie.SEARCHING }) { ui.runOnIdle { link.lose(t) }; shot("80-${t.name.lowercase()}"); ui.onAllNodes(hasClickAction()).assertCountEquals(if (t.again == null) 0 else 1) }
        tap("Nochmal"); assertEquals(1, link.retries)
        fake.home = Home(Phase.LOGGED_OUT, "Melde dich am Handy in MeinPlayer an."); ui.runOnIdle { link.back() }; shot("81-abgemeldet"); fake.home = Home(Phase.LOADING, "MeinPlayer lädt noch. Das dauert einen Moment."); tap("Nochmal prüfen"); shot("82-laedt")
    }

    /** Die Meldung lässt Titel und Balken frei, auch auf der flachsten Anzeige und mit drei Zeilen. */
    private fun stuck(name: String) {
        show(name); val long = "Weiter in einer ganz anderen Qualität, die dieser Anbieter gerade noch hat, weil die bisherige nicht mehr geht"
        for ((n, text) in listOf("73-film-haengt" to "Keine Verbindung. Es geht gleich weiter …", "74-film-haengt-lang" to long)) {
            fake.refuseAgain.clear(); fake.refuseAgain.addAll(List(3) { No(Why.NO_NET, text, soon = true) }); reel.durationMs = 6_720_000; act { start(Item("movie:55", "Der lange Weg nach Hause")) }; reel.positionMs = 2_530_000; idle(600); act { hitch(Hitch.LOST) }; shot(n)
            fun at(t: String) = ui.onNodeWithText(t).fetchSemanticsNode().boundsInRoot
            assertTrue("$name $n über dem Balken: ${at(text)} ${at("42:10")}", at(text).bottom <= at("42:10").top); val panel = ui.onNodeWithContentDescription("Stelle im Film").fetchSemanticsNode().let { it.boundsInRoot.bottom - 48 * it.layoutInfo.density.density }; assertTrue("$name $n stösst an das Bedienfeld: ${at(text)} $panel", at(text).bottom + 10 <= panel); assertTrue("unter dem Titel", at(text).top >= at("Der lange Weg nach Hause").bottom); act { quit() }
        }
    }
    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun noticeInAFilm() = stuck("784x445")
    @Test @Config(qualifiers = "w1032dp-h389dp-land-hdpi") fun noticeInAFilmOnAFlatDisplay() = stuck("1548x583-240")

    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun changingTheSeason() {
        var broken = false; val asked = mutableListOf<Int>()
        here(FakeLink(object : Host by far { override fun episodes(series: Int, season: Int, from: Int, phone: Boolean): Episodes { asked += season; if (broken) throw android.os.RemoteException(); return fake.episodes(series, season, from, phone) } }))
        act { open(Item("series:7", "Dunkle Wasser")) }; ui.onNodeWithContentDescription("Nächste Staffel").performClick(); ui.onNodeWithContentDescription("Nächste Staffel").performClick(); ui.onNodeWithText("Staffel 3").assertIsDisplayed(); assertEquals(listOf(-1, 2, 3), asked)
        broken = true; ui.onNodeWithContentDescription("Vorige Staffel").performClick(); ui.onNodeWithText("Staffel 3").assertIsDisplayed(); ui.onNodeWithText("Das hat gerade nicht geklappt. Versuch es nochmals.").assertIsDisplayed(); shot("25-staffel-kam-nicht")
    }

    /** Fast weisser Film und fast weisse Plakate. */
    private fun pale(name: String) {
        pale = true; still = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }.asImageBitmap(); show(name); shot("90-weiss-start"); readable("90-weiss-start")
        // Der Balken auf dem Plakat: sein Anfang gegen das abgedunkelte Weiss darüber.
        val poster = ui.onNode(hasText("Weiterschauen") and hasClickAction()).fetchSemanticsNode(); val dp = poster.layoutInfo.density.density; val p = picture("90-weiss-start"); val bar = (poster.boundsInRoot.bottom + 12 * dp - 17 * dp).toInt(); val x = (38 * dp).toInt()
        fun at(y: Int) = androidx.compose.ui.graphics.Color(p.getPixel(x, y))
        assertTrue("Balken auf Weiss: ${at(bar)} auf ${at(bar - (6 * dp).toInt())}", contrast(at(bar), at(bar - (6 * dp).toInt())) >= 3f)
        act { openLive() }; act { start(lists.channels.value!!.channels[0]) }; shot("91-weiss-sender"); readable("91-weiss-sender"); act { quit(); home() }
        act { start(Item("movie:55", "Der lange Weg nach Hause")) }; act { reel.durationMs = 6_720_000; reel.positionMs = 2_530_000 }; idle(600); shot("92-weiss-film"); readable("92-weiss-film"); act { reel.loading = true }; shot("93-weiss-laedt")
        val b = picture("93-weiss-laedt"); val turning = ui.onNodeWithContentDescription("Lädt").fetchSemanticsNode().boundsInRoot; val ring = androidx.compose.ui.graphics.Color(b.getPixel(turning.center.x.toInt(), turning.center.y.toInt())); assertTrue("Der Ladering hat einen dunklen Grund: $ring", contrast(androidx.compose.ui.graphics.Color(0xFF4A8FE7), ring) >= 3f)
        val line = ui.onNodeWithContentDescription("Stelle im Film").fetchSemanticsNode().boundsInRoot.bottom - 30 * dp; assertTrue("Der Ladering verdeckt den Balken: ${turning.bottom} $line", turning.bottom + 10 * dp <= line)
    }

    /** Teilt das Auto die Anzeige, wird die Seite schmal oder wieder breit. Man bleibt in der Liste, wo man war. */
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun splittingTheDisplayKeepsThePlace() {
        val wide = mutableStateOf(true); size = "geteilt"; val link = FakeLink(far); session = Session(reel, lock, app.store, link, app.scope, Dispatchers.Unconfined); link.hold(session); session.front = true
        ui.setContent { androidx.compose.foundation.layout.Box(if (wide.value) Modifier.fillMaxSize() else Modifier.width(520.dp).fillMaxHeight()) { CarScreen(session, info.value) { } } }
        act { openLive(); lists.channels("all") }
        val list = androidx.compose.ui.test.SemanticsMatcher("Liste der Sender") { it.config.getOrNull(SemanticsProperties.CollectionInfo)?.rowCount.let { n -> n != null && n > 3 } }
        ui.onNode(list).performScrollToNode(hasText("Doku Welt 7", substring = true))
        for (w in listOf(false, true)) { ui.runOnIdle { wide.value = w }; ui.onNode(hasText("Doku Welt 7", substring = true) and hasClickAction()).assertIsDisplayed(); ui.onNodeWithContentDescription("Zurück").assertIsDisplayed() }
    }
    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun paleFilmAndPosters() = pale("784x445")
    @Test @Config(qualifiers = "w1032dp-h389dp-land-hdpi") fun paleFilmOnAFlatDisplay() = pale("1548x583-240")
    @Test @Config(qualifiers = "w521dp-h960dp-port-xhdpi") fun paleFilmUpright() = pale("1042x1920-320")

    /** Am Tag meldet Android Auto den hellen Modus. Die App bleibt dunkel und genauso lesbar. */
    @Test @Config(qualifiers = "w847dp-h481dp-land-notnight-148dpi") fun byDay() {
        show("784x445-tag"); shot("01-start"); readable("01-start"); act { open(Area.SERIES) }; shot("02-serien"); readable("02-serien"); act { open(Item("series:7", "Dunkle Wasser")) }; shot("03-serie"); readable("03-serie"); act { home(); openLive() }; shot("07-live"); readable("07-live")
        assertTrue(picture("07-live").getPixel(2, 2).let { android.graphics.Color.red(it) < 40 })
    }

    /** Hochkant ist Platz für den Titel der Serie und die Namen der Sender, nicht nur für ihren Anfang. */
    @Test @Config(qualifiers = "w521dp-h960dp-port-xhdpi") fun uprightShowsWholeNames() {
        show("1042x1920-320"); act { open(Item("series:7", "Dunkle Wasser")) }; whole("Dunkle Wasser"); ui.onNodeWithContentDescription("Nächste Staffel").assertIsDisplayed(); act { home(); openLive() }; whole("Alpenblick 0"); whole("Jetzt: Die Reportage vom See"); tap("Alle"); assertEquals("all", session.lists.group)
    }

    /** Der letzte Knopf endet genau unter dem Ende der Kopfzeile. */
    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun buttonsReachTheEdge() {
        here(); act { start(Item("movie:55", "Film")) }
        fun right(t: String) = ui.onNode(hasText(t) and hasClickAction()).fetchSemanticsNode().boundsInRoot.right
        assertEquals(right("Ausfüllen"), right("Beenden"), 1.1f)
    }

    /** Ein Titel über zwei Zeilen lässt dem Knopf darunter Luft. */
    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun longTitleKeepsClearOfTheButton() {
        val long = "Die ganz und gar unglaubliche Geschichte vom Donaudampfschiff"; fake.home = fake.home.copy(resume = fake.home.resume.take(3).map { it.copy(title = long, line = "S12 F118") }); here()
        val line = ui.onAllNodes(hasText("S12 F118"), useUnmergedTree = true).fetchSemanticsNodes().first(); val button = ui.onNode(hasText("Weiterschauen") and hasClickAction()).fetchSemanticsNode(); val gap = (button.boundsInRoot.top - line.boundsInRoot.bottom) / line.layoutInfo.density.density
        assertTrue("$gap dp", gap >= 7f)
    }

    /** Ein Tipp auf den Balken springt; der Finger braucht den dünnen Strich nicht zu treffen. */
    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun tappingTheBarJumps() {
        here(); act { start(Item("movie:55", "Film")) }; idle(600); ui.waitForIdle()
        ui.onNodeWithContentDescription("Stelle im Film").performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 2f, 4f)) }; idle(500); assertEquals(45_000.0, reel.positionMs.toDouble(), 1_000.0); assertEquals(1, reel.seeks)
    }

    /** Vom Zeigen bis zum Laufen mit echten Tipps, und zurück in die Liste, wo man war. */
    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun tappingThroughChannels() {
        here(); tap("Live-TV"); tap("Alle"); ui.onNode(androidx.compose.ui.test.SemanticsMatcher("Liste der Sender") { it.config.getOrNull(SemanticsProperties.CollectionInfo)?.rowCount.let { n -> n != null && n > 3 } }).performScrollToNode(hasText("Doku Welt 7", substring = true)); ui.onNode(hasText("Doku Welt 7", substring = true) and hasClickAction()).performClick(); ui.waitForIdle()
        assertEquals("live:s7", reel.opened.single().key); tap("Beenden"); ui.onNode(hasText("Doku Welt 7", substring = true) and hasClickAction()).assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w1548dp-h583dp-land-mdpi") fun onThePhoneThereIsNoStartButton() {
        show("seite-auf-dem-handy"); act { placed(false) }; ui.onAllNodes(hasClickAction()).assertCountEquals(0); shot("")
    }

    /** Ein Anruf hält den Film an, während die Knöpfe verborgen sind: Dann müssen sie wieder da sein. */
    @Test @Config(qualifiers = "w1548dp-h583dp-land-mdpi") fun buttonsComeBackWhenSomethingElsePauses() {
        show("anruf"); act { start(Item("movie:55", "Film")) }; ui.mainClock.advanceTimeBy(7_000); ui.onNodeWithText("Pause").assertDoesNotExist()
        ui.runOnIdle { reel.pause() }; ui.onNodeWithText("Weiter").assertIsDisplayed()
        ui.tapMiddle(); ui.onNodeWithText("Weiter").assertIsDisplayed()
    }
    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.tapMiddle() = onNode(isRoot()).performTouchInput { click(center) }

    private fun phone(name: String, result: Boolean, good: Boolean = false) {
        app.store.clear()
        if (result) listOf("Geöffnet auf einer zweiten Anzeige (Auto): 1548 × 583 px, 160 dpi, 60 Hz", "Berührung angekommen", "Film gestartet bei 0:00, gestreamt", "Erstes Bild an die Anzeige übergeben (1280 × 720, 50 Bilder/s, H.264, Decoder c2.beispiel.avc in Hardware)", "Ton läuft",
            "Gespielt 0:42, etwa 50 Bilder/s: 785 Bilder verloren, 1315 gezeigt, fast alle auf einmal nach 0:23; 1 Unterbruch, zusammen 2,5 s",
            "Angehalten bei 0:42: Seite nicht mehr im Vordergrund, Handy dunkel und gesperrt", "Seite nicht mehr sichtbar, Handy dunkel und gesperrt", "Geht nicht: der Zugang ist belegt", "Neuer Versuch bei 0:42 (es kam nichts mehr)", "GPS-Sperre: Das Auto rollt").forEach(app.store::log)
        val checks = checks(if (good) Tie.READY else Tie.MISSING, if (good) fake.home else null, good)
        ui.setContent { PhoneScreen(app.store, checks, good, null, {}, {}, {}, result) }; ui.waitForIdle(); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/$name.png"); ui.onAllNodesWithText("Film starten").assertCountEquals(0)
    }
    // Hohe Bilder, damit auch der untere Teil der Anleitung zu sehen ist.
    @Test @Config(qualifiers = "w393dp-h1500dp-xhdpi") fun phoneWholeGuide() = phone("handy-anleitung-ganz", false)
    @Test @Config(qualifiers = "w393dp-h852dp-xhdpi") fun phoneGuide() = phone("handy-anleitung", false, good = true)
    @Test @Config(qualifiers = "w393dp-h852dp-xhdpi") fun phoneResult() = phone("handy-ergebnis", true)
    @Test @Config(qualifiers = "w840dp-h800dp-xhdpi") fun phoneUnfolded() = phone("handy-aufgeklappt", false, good = true)
}
