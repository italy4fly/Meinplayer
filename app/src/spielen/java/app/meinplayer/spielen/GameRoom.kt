package app.meinplayer.spielen

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.annotation.Keep
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.Graph
import app.meinplayer.Playroom
import app.meinplayer.R
import app.meinplayer.sinceBoot
import app.meinplayer.data.Spielbuch
import app.meinplayer.data.guarded
import app.meinplayer.graph
import app.meinplayer.heldenkino.CinemaSaves
import app.meinplayer.inselretter.RescueSaves
import app.meinplayer.klotzhafen.HarbourSaves
import app.meinplayer.spiel.Allowance
import app.meinplayer.spiel.GameActivity
import app.meinplayer.spiel.Home
import app.meinplayer.spiel.SaveKind
import app.meinplayer.spiel.Time
import app.meinplayer.ui.rememberNow
import app.meinplayer.wuerfelwelt.CubeSaves
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/**
 * Ein Spiel auf der Seite „Spielen“.
 * @param line sagt mit wenigen Wörtern, was man dort tut
 * @param asleep steht da, wenn für heute genug gespielt ist; dazu gehört das Bild [night]
 * @param choosable Eltern entscheiden je Kind, ob es zu sehen ist und ob es zur Spielzeit zählt
 * @param kind woran sich zwei Spielstände unterscheiden; null = seine Spielstände bleiben auf dem Gerät
 */
class Game(val id: String, val title: String, val line: String, val asleep: String, @param:DrawableRes val day: Int, @param:DrawableRes val night: Int, val page: Class<out Activity>, val choosable: Boolean = false, val kind: SaveKind? = null)

@Keep // Wird über seinen Namen gefunden, siehe Playroom.
class GameRoom(context: Context, private val graph: Graph) : Playroom {
    private val saves = File(context.filesDir, "spielen")
    val time = GameTime(File(saves, "zeit.json"), System::currentTimeMillis, ::sinceBoot, Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0), ZoneId.systemDefault(), ::netTime, graph.spielbuch)

    /** Das Kinderradio. Es gehört zu „Spielen“ und läuft auch neben einem Spiel weiter. */
    val radio = KidsRadio(context, graph, this, saves)

    /** Ein weiteres Spiel ist ein weiterer Eintrag hier. */
    val games = listOf(
        Game("klotzhafen", "Klotzhafen", "Bau dir deinen eigenen Hafen.", "Der Hafen schläft. Morgen geht es weiter.", R.drawable.spiel_klotzhafen, R.drawable.spiel_klotzhafen_nacht, KlotzhafenActivity::class.java, kind = HarbourSaves),
        Game("heldenkino", "Heldenkino", "Erfinde Helden und dreh Filme.", "Die Helden schlafen. Morgen geht es weiter.", R.drawable.spiel_heldenkino, R.drawable.spiel_heldenkino_nacht, HeldenkinoActivity::class.java, kind = CinemaSaves),
        Game("inselretter", "Inselretter", "Plane den Weg und hilf den Tieren.", "Die Inseln schlafen. Morgen geht es weiter.", R.drawable.spiel_inselretter, R.drawable.spiel_inselretter_nacht, InselretterActivity::class.java, kind = RescueSaves),
        Game("wuerfelwelt", "Würfelwelt", "Grab, sammle und bau, was du willst.", "Die Würfelwelt schläft. Morgen geht es weiter.", R.drawable.spiel_wuerfelwelt, R.drawable.spiel_wuerfelwelt_nacht, WuerfelweltActivity::class.java, kind = CubeSaves),
    ) + moreGames
    private val kinds = games.mapNotNull { g -> g.kind?.let { g.id to it } }.toMap()

    // ---- Offene Spiele ----

    /** Jede Seite eines Spiels, vom Entstehen bis sie ganz weg ist. Nur auf dem Hauptfaden geändert. */
    private val pages: MutableMap<Activity, String> = ConcurrentHashMap()
    /** Davon die, die zu sehen sind, und die, die gerade bedient wird. */
    private val shown = HashSet<Activity>()
    private var front: GameActivity<*, *, *>? = null

    private val children = graph.user.family.map { f -> f.children.map { it.id } }.distinctUntilChanged()
    private fun kids() = graph.user.family.value.children.mapTo(HashSet()) { it.id }
    private val keeper = Buchhalter(saves, graph.spielbuch, kinds, graph.device, ::kids, pages::containsValue, { game -> graph.scope.launch(Dispatchers.Main) { pages.filterValues { it == game }.keys.filter { it !in shown }.forEach(Activity::finish) } })
    /** Die Spielstände aller Geräte, für die Eltern. */
    var desk: SaveDesk = BookDesk(graph.scope, keeper, graph.spielbuch, children, graph.sync.peers, kinds, pages::containsValue)
        internal set

    override val icon get() = R.drawable.ic_spielen
    override fun shows(kid: String) = time.of(kid).limit > 0 && time.here(kid)
    @Composable override fun Page() = GamePage(this)
    @Composable override fun Settings() = GameSettings(this)

    init {
        // Auch die Erinnerungen gehen beim Koppeln mit; beide müssen davon erfahren.
        val others = graph.user.renamed
        graph.user.renamed = { ids -> keeper.rename(ids) { others(ids) }; time.rename(ids); radio.rules.rename(ids); hear(graph.spielbuch.book.value, kids().mapTo(HashSet()) { ids[it] ?: it }) }
        // Mit einem Profil gehen auch seine Spielstände, egal auf welchem Gerät es gelöscht wurde. Gelöscht wird nur, was eben noch da war: Eine unlesbare Datei beim Start darf nie alles mitnehmen.
        graph.scope.launch {
            var before = emptySet<String>()
            graph.user.family.map { f -> f.profiles.mapTo(HashSet()) { it.id } }.distinctUntilChanged().collect { now -> guarded { val gone = before - now; if (gone.isNotEmpty()) close(); gone.forEach(::forget) }; before = now }
        }
    }

    private fun hear(book: Spielbuch, kids: Set<String>) { time.hear(book, kids); radio.rules.hear(book, kids) }

    init {
        val kids = kids()
        time.enrol(kids); radio.rules.enrol(kids)
        combine(graph.spielbuch.book, children) { b, all -> b to all.toSet() }.onEach { (b, all) -> guarded { hear(b, all) } }.launchIn(graph.scope)
        // Nach jeder Änderung am Regal, auch gleich beim Start: Dann kommt ins Spielbuch, was noch nie darin stand.
        combine(graph.spielbuch.book.map { b -> b.kids.mapValues { it.value.saves } }.distinctUntilChanged(), children) { _, _ -> }.conflate().onEach { guarded { keeper.tidy() } }.flowOn(Dispatchers.IO).launchIn(graph.scope)
        graph.spielbuch.before = { time.report(kids()); keeper.tidy() }
        // Geben die Eltern auf einem anderen Gerät noch etwas Zeit, wacht auch ein offenes Spiel wieder auf.
        var slept = false
        fun sleeps(a: Activity?) = a != null && time.of(graph.user.active.id).let { t -> games.any { it.id == pages[a] && t.sleeps(it) } }
        time.book.onEach {
            val a = front; val now = sleeps(a)
            if (slept && !now && a != null && a.play.ending) a.play.morning()
            slept = now
        }.launchIn(graph.scope)
        (context.applicationContext as Application).registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, state: Bundle?) {
                val game = games.firstOrNull { it.page == a.javaClass }?.id ?: return
                // Holt Android nach einem Neustart gleich das Spiel zurück, war die Datei noch nie geprüft. Eine unlesbare muss vor dem Spiel geheilt sein.
                graph.user.active.takeIf { it.child && !keeper.knows(it.id, game) && !keeper.settled(it.id, game) }?.let { keeper.tidy(it.id, game) }
                synchronized(keeper.gate) { pages[a] = game }
            }
            override fun onActivityStarted(a: Activity) { if (a in pages) { shown += a; graph.sync.playing(true) } }
            override fun onActivityResumed(a: Activity) { if (a in pages) { front = a as? GameActivity<*, *, *>; slept = sleeps(a) } }
            override fun onActivityPaused(a: Activity) { if (front === a) front = null }
            override fun onActivityStopped(a: Activity) { shown -= a }
            override fun onActivitySaveInstanceState(a: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(a: Activity) { pages.remove(a)?.let { if (!a.isChangingConfigurations) tidy(it) } }
        })
    }

    /** Für das Kind, das gerade angemeldet ist. */
    private fun tidy(game: String) = graph.user.active.id.let { kid -> graph.scope.launch(Dispatchers.IO) { keeper.tidy(kid, game) } }
    /** Legt den Stand dieser Seite schon jetzt ab, bevor die Eltern daran etwas ändern. */
    fun file(a: Activity) { pages[a]?.let(::tidy) }

    /** Eine Seite ist nicht mehr zu sehen, ihr Stand ist gesichert. Auch wer mit der Home-Taste geht, gibt ihn den anderen Geräten noch weiter. */
    fun left(a: Activity) {
        time.flush()
        if (a.isChangingConfigurations) return
        pages[a]?.let(::tidy)
        if (shown.isEmpty()) graph.sync.playing(false)
    }

    /** Schliesst, was hinten noch offen liegt. Gesichert ist es schon. Ginge in einem gelöschten Profil das Spiel weiter, läge sein Stand danach wieder da. */
    private fun close() = pages.keys.filter { it !in shown }.forEach(Activity::finish)

    /** Jedes Kind hat je Spiel seinen eigenen Stand. */
    fun save(game: String, kid: String) = "${saves.name}/$game-$kid.txt"

    /** Der Stand und die Spielzeit des Kindes, das gerade angemeldet ist. null, wenn hier niemand spielen darf. */
    fun home(game: String): Home? {
        // Auch wenn das System die Seite von sich aus wieder öffnet: Gespielt wird nur in einem Kinderprofil, das es darf.
        val kid = graph.user.active.takeIf { it.child && shows(it.id) }?.id ?: return null
        time.enter(kid)
        if (game in time.of(kid).hidden) return null
        val radio = radio.takeIf { radio.rules.of(kid).stations.isNotEmpty() }
        // Was keine Spielzeit braucht, geht auch nach dem Feierabend noch. Das Radio schläft dann schon, und ein Knopf ohne Wirkung wäre ein Rätsel.
        if (game in time.of(kid).free) return Home(save(game, kid), game, { this.radio.played(); Time.ENOUGH }, radio?.takeIf { time.of(kid).left > 0 })
        return Home(save(game, kid), game, object : Allowance { override fun spend(ms: Long) = time.spend(kid, ms); override fun later(): Boolean { time.later(kid); return true } }, radio) { time.of(kid).over }
    }

    private fun forget(kid: String) { time.forget(kid); radio.rules.forget(kid); keeper.forget(kid) }

    private var opening: Job? = null

    /**
     * Läuft hier noch etwas, endet es zuerst: Zwei Töne durcheinander verwirren, und ein Zugang erlaubt nur eine Wiedergabe, die sonst jemand anderem fehlte. Die Stelle ist gemerkt.
     * Was auf einem anderen Fernseher läuft, bleibt: Dort schaut vielleicht jemand zu.
     * Kommt gerade ein Stand von einem anderen Gerät an, wartet das Spiel kurz darauf. Sonst baute das Kind am alten weiter.
     */
    fun open(context: Context, game: Game) {
        if (graph.player.state.value.let { it.item != null && !it.casting }) graph.player.stop()
        if (opening?.isActive == true) return
        val kid = graph.user.active.id; val start = { context.startActivity(Intent(context, game.page)) }
        opening = graph.scope.launch {
            val waits = graph.sync.linked || !keeper.settled(kid, game.id)
            if (waits) withTimeoutOrNull(WAIT) { if (graph.sync.linked) graph.sync.settle(WAIT); if (!keeper.settled(kid, game.id)) tidy(game.id).join() }
            // Wer inzwischen weggegangen ist, dem springt kein Spiel mehr entgegen.
            if (!waits || graph.sync.seen && graph.user.active.id == kid) start()
        }
    }
}

/** So lange darf ein Tipp auf ein Spiel höchstens dauern. */
private const val WAIT = 1_500L

/** Wie weit die Netzzeit der Laufzeit des Geräts voraus ist. Einmal gefragt genügt: Danach zählt dieselbe Uhr weiter. */
private var netAhead: Long? = null
private fun netTime(): Long? {
    // Ohne Netz seit dem Einschalten wirft Android hier einen Fehler, je nach Gerät einen anderen.
    if (netAhead == null && Build.VERSION.SDK_INT >= 33) netAhead = try { SystemClock.currentNetworkTimeClock().millis() - sinceBoot() } catch (_: RuntimeException) { null }
    return netAhead?.plus(sinceBoot())
}

/** Die Spielzeit eines Kindes, wie sie gerade steht. Die Minute dabei, weil um 4 Uhr früh ein neuer Tag beginnt, auch wenn niemand etwas tippt. */
@Composable
fun GameRoom.allotment(kid: String): Allotment {
    val book by time.book.collectAsStateWithLifecycle()
    val now = rememberNow()
    return remember(book, now / 60, kid) { time.of(kid) }
}

/** Für heute ist in diesem Spiel genug gespielt. */
internal fun Allotment.sleeps(game: Game) = over && game.id !in free

private fun minutes(ms: Long) = ((ms + Allotment.MINUTE - 1) / Allotment.MINUTE).let { if (it == 1L) "1 Minute" else "$it Minuten" }

/** Was in den Einstellungen unter der Spielzeit eines Kindes steht. */
@Composable
internal fun GameRoom.summary(kid: String) = allotment(kid).let { if (it.limit == 0 || time.here(kid)) it.summary() else if (linked()) "${it.summary()}. $AWAY_TEXT" else AWAY_TEXT }
/** Dasselbe für das Kinderradio. */
@Composable
internal fun GameRoom.radioSummary(kid: String): String {
    val rules by radio.rules.kids.collectAsStateWithLifecycle(); val on = allotment(kid).limit > 0; val here = time.here(kid)
    return rules[kid].orDefault().summary(on && here, elsewhere = on && !here && linked())
}
/** Mit anderen Geräten verbunden? */
@Composable
internal fun linked() = LocalContext.current.graph.user.family.collectAsStateWithLifecycle().value.link != null
/** Ist eine Fernbedienung verbunden, die auch mit dunklem Bildschirm weitergibt? */
@Composable
internal fun stays() = LocalContext.current.graph.sync.peers.collectAsStateWithLifecycle().value.any { it.stays > 0 }
internal fun Stuck.text(kid: String) = if (tooNew) tooNew(kid, game) else tooBig(kid, game)

/** Für Eltern: was gilt und was heute noch übrig ist. */
internal fun Allotment.summary() = when {
    limit == 0 -> "Aus. „Spielen“ ist in diesem Profil nicht zu sehen."
    limit >= Allotment.ALL && cap == null -> "Uneingeschränkt"
    over -> "${daily(limit)}, für heute aufgebraucht"
    cap != null -> "Heute noch ${minutes(left)}, sonst ${daily(limit).replaceFirstChar(Char::lowercase)}"
    used + apart < Allotment.MINUTE -> daily(limit)
    else -> "${daily(limit)}, heute noch ${minutes(left)}"
}
internal fun daily(limit: Int) = if (limit >= Allotment.ALL) "Uneingeschränkt" else "$limit Minuten am Tag"
internal fun choice(minutes: Int) = when { minutes == 0 -> "Aus"; minutes >= Allotment.ALL -> "Uneingeschränkt"; else -> "$minutes Minuten" }
internal const val OFF_TEXT = "„Spielen“ ist in diesem Profil nicht zu sehen"
internal const val LIMITLESS_TEXT = "Keine Grenze: Das Spiel wird nie von selbst beendet"
internal const val TEN = "Heute noch 10 Minuten"
/** Ist noch mehr übrig, nimmt der Tipp Zeit weg. Ohne Zahl: „Uneingeschränkt“ sind am Morgen noch über tausend Minuten. */
internal val Allotment.tenText get() = if (left > 10 * Allotment.MINUTE) "Ab jetzt gerechnet, danach ist für heute Schluss" else "Ab jetzt gerechnet, auch wenn die Zeit schon um ist"
internal const val NO_PIN = "Ohne Eltern-PIN kann jeder, der MeinPlayer öffnet, die Spielzeit ändern, auch dein Kind."
internal fun shown(game: Game) = "${game.title} anzeigen"
internal fun counted(game: Game) = "${game.title} zählt zur Spielzeit"
internal const val FREE_TEXT = "Aus: Sie geht auch noch, wenn die anderen Spiele schon schlafen"
internal const val VOICE = "Stimme in den Spielen"
internal const val VOICE_LINE = "Anhören und aussuchen"
internal const val VOICE_TEXT = "Gilt für alle Spiele auf diesem Gerät. Beim Aussuchen spricht jede Stimme einen Satz."
internal const val STORYTELLER = "Erzählerin"
internal const val NO_VOICE = "Auf diesem Gerät ist keine deutsche Stimme eingerichtet. Die Spiele gehen auch ohne."
internal const val MORE_VOICES = "Weitere Stimmen laden"
internal const val MORE_VOICES_TEXT = "Öffnet die Seite des Geräts dafür und braucht einmal Internet"
/** Von sich aus gibt es die Seite manchmal doch nicht, oder sie gehört nur dem System. */
internal fun load(context: Context, page: Intent) { try { context.startActivity(page) } catch (_: android.content.ActivityNotFoundException) { } catch (_: SecurityException) { } }
