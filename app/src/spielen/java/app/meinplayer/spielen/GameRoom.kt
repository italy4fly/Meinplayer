package app.meinplayer.spielen

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.annotation.Keep
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.Graph
import app.meinplayer.Playroom
import app.meinplayer.R
import app.meinplayer.sinceBoot
import app.meinplayer.data.guarded
import app.meinplayer.spiel.Home
import app.meinplayer.spiel.SaveKind
import app.meinplayer.ui.rememberNow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import java.time.ZoneId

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
    val time = GameTime(File(saves, "zeit.json"), System::currentTimeMillis, ::sinceBoot, Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0), ZoneId.systemDefault(), ::netTime)

    /** Das Kinderradio. Es gehört zu „Spielen“ und läuft auch neben einem Spiel weiter. */
    val radio = KidsRadio(context, graph, this, saves)

    /** Die Spielstände aller Geräte, für die Eltern. */
    var desk: SaveDesk = EmptyDesk
        internal set

    /** Ein weiteres Spiel ist ein weiterer Eintrag hier. */
    val games = listOf(
        Game("klotzhafen", "Klotzhafen", "Bau dir deinen eigenen Hafen.", "Der Hafen schläft. Morgen geht es weiter.", R.drawable.spiel_klotzhafen, R.drawable.spiel_klotzhafen_nacht, KlotzhafenActivity::class.java),
        Game("heldenkino", "Heldenkino", "Erfinde Helden und dreh Filme.", "Die Helden schlafen. Morgen geht es weiter.", R.drawable.spiel_heldenkino, R.drawable.spiel_heldenkino_nacht, HeldenkinoActivity::class.java),
        Game("inselretter", "Inselretter", "Plane den Weg und hilf den Tieren.", "Die Inseln schlafen. Morgen geht es weiter.", R.drawable.spiel_inselretter, R.drawable.spiel_inselretter_nacht, InselretterActivity::class.java),
        Game("wuerfelwelt", "Würfelwelt", "Grab, sammle und bau, was du willst.", "Die Würfelwelt schläft. Morgen geht es weiter.", R.drawable.spiel_wuerfelwelt, R.drawable.spiel_wuerfelwelt_nacht, WuerfelweltActivity::class.java),
    ) + moreGames

    override val icon get() = R.drawable.ic_spielen
    override fun shows(kid: String) = time.of(kid).limit > 0 && time.here(kid)
    @Composable override fun Page() = GamePage(this)
    @Composable override fun Settings() = GameSettings(this)

    init {
        // Auch die Erinnerungen gehen beim Koppeln mit; beide müssen davon erfahren.
        val others = graph.user.renamed
        graph.user.renamed = { ids -> others(ids); time.rename(ids); radio.rules.rename(ids); move(ids) }
        // Mit einem Profil gehen auch seine Spielstände, egal auf welchem Gerät es gelöscht wurde. Gelöscht wird nur, was eben noch da war: Eine unlesbare Datei beim Start darf nie alles mitnehmen.
        graph.scope.launch {
            var before = emptySet<String>()
            graph.user.family.map { f -> f.profiles.mapTo(HashSet()) { it.id } }.distinctUntilChanged().collect { now -> guarded { (before - now).forEach(::forget) }; before = now }
        }
    }

    /** Jedes Kind hat je Spiel seinen eigenen Stand. */
    fun save(game: String, kid: String) = "${saves.name}/$game-$kid.txt"

    /** Der Stand und die Spielzeit des Kindes, das gerade angemeldet ist. null, wenn hier niemand spielen darf. */
    fun home(game: String): Home? {
        // Auch wenn das System die Seite von sich aus wieder öffnet: Gespielt wird nur in einem Kinderprofil, das es darf.
        val kid = graph.user.active.takeIf { it.child && shows(it.id) }?.id ?: return null
        time.enter(kid)
        if (game in time.of(kid).hidden) return null
        val radio = radio.takeIf { radio.rules.of(kid).stations.isNotEmpty() }
        if (game in time.of(kid).free) return Home(save(game, kid), game, radio = radio)
        return Home(save(game, kid), game, { time.spend(kid, it) }, radio) { time.of(kid).over }
    }

    private fun forget(kid: String) { time.forget(kid); radio.rules.forget(kid); saves.listFiles().orEmpty().filter { "-$kid.txt" in it.name }.forEach { it.delete() } }

    private fun move(ids: Map<String, String>) = ids.filter { (old, new) -> old != new }.forEach { (old, new) ->
        saves.listFiles().orEmpty().filter { it.name.endsWith("-$old.txt") }.forEach { f -> File(saves, f.name.removeSuffix("$old.txt") + "$new.txt").let { if (!it.exists()) f.renameTo(it) } }
    }

    /**
     * Läuft hier noch etwas, endet es zuerst: Zwei Töne durcheinander verwirren, und ein Zugang erlaubt nur eine Wiedergabe, die sonst jemand anderem fehlte. Die Stelle ist gemerkt.
     * Was auf einem anderen Fernseher läuft, bleibt: Dort schaut vielleicht jemand zu.
     */
    fun open(context: Context, game: Game) {
        if (graph.player.state.value.let { it.item != null && !it.casting }) graph.player.stop()
        context.startActivity(Intent(context, game.page))
    }
}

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

/** Für Eltern: was gilt und was heute noch übrig ist. */
internal fun Allotment.summary() = when {
    limit == 0 -> "Aus. „Spielen“ ist in diesem Profil nicht zu sehen."
    limit >= Allotment.ALL && cap == null -> "Uneingeschränkt"
    over -> "${daily(limit)}, für heute aufgebraucht"
    cap != null -> "Heute noch ${minutes(left)}, sonst ${daily(limit).replaceFirstChar(Char::lowercase)}"
    used < Allotment.MINUTE -> daily(limit)
    else -> "${daily(limit)}, heute noch ${minutes(left)}"
}
internal fun daily(limit: Int) = if (limit >= Allotment.ALL) "Uneingeschränkt" else "$limit Minuten am Tag"
internal fun choice(minutes: Int) = when { minutes == 0 -> "Aus"; minutes >= Allotment.ALL -> "Uneingeschränkt"; else -> "$minutes Minuten" }
internal const val OFF_TEXT = "„Spielen“ ist in diesem Profil nicht zu sehen"
internal const val LIMITLESS_TEXT = "Keine Grenze: Das Spiel wird nie von selbst beendet"
internal const val TEN = "Heute noch 10 Minuten"
internal const val TEN_TEXT = "Ab jetzt gerechnet, auch wenn die Zeit schon um ist"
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
