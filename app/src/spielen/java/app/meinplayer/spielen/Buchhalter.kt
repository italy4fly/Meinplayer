package app.meinplayer.spielen

import android.util.AtomicFile
import android.util.Log
import app.meinplayer.data.Head
import app.meinplayer.data.Peer
import app.meinplayer.data.Shelf
import app.meinplayer.data.Spielbuch
import app.meinplayer.data.SpielbuchStore
import app.meinplayer.data.built
import app.meinplayer.data.chosen
import app.meinplayer.data.dropped
import app.meinplayer.data.fetched
import app.meinplayer.data.followed
import app.meinplayer.data.joined
import app.meinplayer.data.shelf
import app.meinplayer.spiel.SaveKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Bringt die Spielstände dieses Geräts ins Spielbuch und die der anderen in die Spiele.
 * Das Spiel selbst weiss davon nichts: Es liest und schreibt seine Datei wie immer. Nach jeder Änderung daran wird sie hier abgelegt ([tidy]), und ersetzt wird sie nur,
 * solange niemand spielt und was darin stand schon im Spielbuch steht. So geht auf keinem Weg etwas verloren, was ein Kind gebaut hat.
 * Alles hier liest und schreibt Dateien und gehört darum neben den Hauptfaden.
 * @param folder darin liegt je Kind und Spiel eine Datei  @param device so heisst dieses Gerät bei den anderen
 * @param busy gibt es gerade eine Seite dieses Spiels, auch wenn sie nicht zu sehen ist?
 * @param close schliesst sie, falls sie nicht zu sehen ist. Danach kommt [tidy] noch einmal.
 */
class Buchhalter(
    private val folder: File, private val store: SpielbuchStore, private val kinds: Map<String, SaveKind>, private val device: String, private val kids: () -> Set<String>,
    private val busy: (String) -> Boolean = { false }, private val close: (String) -> Unit = { }, private val clock: () -> Long = System::currentTimeMillis,
) {
    /** Immer nur einer räumt auf. */
    private val lock = Any()
    /** Nur ganz kurz, während eine Datei ersetzt wird: Darauf wartet auch ein Spiel, das eben aufgeht. */
    val gate = Any()

    private data class Stamp(val at: Long, val size: Long)
    /** @param base Kennung des Stands, der genau so in der Datei steht; null = darin ist noch nichts gebaut */
    private data class Seen(val file: Stamp?, val base: String?)
    /** So war es beim letzten Mal in Ordnung. Solange sich daran nichts ändert, muss niemand die Datei lesen. */
    private val seen = ConcurrentHashMap<String, Seen>()
    private val compared = HashMap<String, Set<String>>()

    /** Kind und Spiel, deren Stand zu gross ist, um mitzugehen. */
    val big: StateFlow<Set<Pair<String, String>>> get() = _big
    private val _big = MutableStateFlow(emptySet<Pair<String, String>>())

    private fun name(kid: String, game: String) = "$game-$kid.txt"
    private fun file(kid: String, game: String) = File(folder, name(kid, game))
    private fun old(f: File) = File(f.path + ".bak")
    private fun there(f: File) = f.exists() || old(f).exists()
    private fun stamp(f: File) = if (there(f)) Stamp(f.lastModified(), f.length()) else null

    fun tidy() = kids().forEach { kid -> kinds.keys.forEach { tidy(kid, it) } }

    fun tidy(kid: String, game: String) = synchronized(lock) {
        try {
            var n = 0
            // Schreibt das Spiel dazwischen noch einmal, geht es von vorn los.
            while (kid in kids() && n++ < 5 && !pass(kid, game)) Unit
        } catch (e: Exception) {
            // Ein Stand, an dem etwas scheitert, hält weder die anderen Spiele noch den Abgleich auf. Die Meldung selbst könnte Inhalte enthalten.
            if (e !is IOException && e !is RuntimeException) throw e
            Log.i("MeinPlayer", "Spielstand für $game nicht abgelegt: ${e.javaClass.simpleName}")
        }
    }

    /** Wurde die Datei schon einmal angesehen, seit die App läuft? */
    fun knows(kid: String, game: String) = seen.containsKey(name(kid, game))

    /** Ist nichts zu tun? Schnell genug für den Hauptfaden. */
    fun settled(kid: String, game: String): Boolean {
        if (game !in kinds) return true
        val heads = store.book.value.shelf(kid, game).heads; val base = store.base(kid, game); val at = stamp(file(kid, game))
        if (at == null && base == null) return heads.isEmpty()
        return seen[name(kid, game)] == Seen(at, base?.id) && if (base == null) heads.isEmpty() else heads.any { it.id == base.id }
    }

    private enum class Local { NOTHING, FILED, STUCK, AGAIN }

    /** @return false: noch einmal */
    private fun pass(kid: String, game: String): Boolean {
        val kind = kinds.getValue(game); val f = file(kid, game); val at = stamp(f)
        val local = enter(kid, game, kind, f, at)
        if (local == Local.AGAIN) return false
        join(kid, game, kind)
        if (local == Local.STUCK) return true
        val heads = store.book.value.shelf(kid, game).heads; val base = store.base(kid, game)
        if (local == Local.NOTHING) return heads.filter { core(it, kind) != null }.maxWithOrNull(NEWEST)?.let { install(kid, game, f, at, it) } != false
        if (base == null || heads.any { it.id == base.id }) return true
        // Woanders ging es weiter, oder die Eltern haben gewählt.
        val next = heads.filter { h -> base.vv.all { (who, n) -> n <= (h.vv[who] ?: 0) } }.maxWithOrNull(NEWEST)
        if (next == null) {
            // Aus dem Spielbuch verschwunden, etwa weil es verloren ging. Hier ist der Stand noch da.
            store.change { b -> b.shelf(kid, game) { if (it.heads.any { h -> h.id == base.id }) it else it.copy(heads = it.heads + base) } }
            return true
        }
        val core = core(next, kind) ?: return true
        // Dasselbe gebaut: Dann bleibt auch die Seite, auf der das Kind gerade war.
        if (core == store.text(base.sha)?.let(kind::core)) { store.base(kid, game, next); seen[name(kid, game)] = Seen(at, next.id); return true }
        return install(kid, game, f, at, next)
    }

    /** null = nicht hier oder für dieses Gerät nicht zu lesen. So ein Stand kommt nie in ein Spiel. */
    private fun core(h: Head, kind: SaveKind) = if (h.form <= kind.form) store.text(h.sha)?.let(kind::core) else null

    /** Legt ab, was seit dem letzten Mal gebaut wurde. */
    private fun enter(kid: String, game: String, kind: SaveKind, f: File, at: Stamp?): Local {
        val base = store.base(kid, game); val key = name(kid, game)
        if (at == null && base == null) return Local.NOTHING
        if (seen[key] == Seen(at, base?.id)) return if (base == null) Local.NOTHING else Local.FILED
        val text = if (at == null) null else read(f, game) ?: return Local.STUCK
        val core = text?.let(kind::core) ?: return heal(kid, game, kind, f, at, base)
        if (stamp(f) != at) return Local.AGAIN
        _big.update { it - (kid to game) }
        // Ein Spiel nur zu öffnen, ist noch kein eigener Stand.
        if (base == null && core.isEmpty()) { seen[key] = Seen(at, null); return Local.NOTHING }
        val was = base?.let { store.text(it.sha) }
        if (was != null && kind.core(was) == core) { seen[key] = Seen(at, base.id); return Local.FILED }
        if (!store.fits(text)) { _big.update { it + (kid to game) }; return Local.STUCK }
        val sha = store.put(text); var made: Head? = null; val now = clock()
        // Die Datei weiss selbst, wann zuletzt gespielt wurde. Liegt nur ihre Sicherung da oder ging die Uhr vor, gilt jetzt.
        val day = at?.at?.takeIf { it in 1..now } ?: now; val keep = was != null && kind.anew(was, text)
        store.change { b -> b.shelf(kid, game) { s -> s.built(base, store.me, now, sha, device, kind.form, kind.line(text), day, keep).also { n -> made = n.heads.first { it !in s.heads } } } }
        store.base(kid, game, made); seen[key] = Seen(at, made!!.id)
        return Local.FILED
    }

    /** @return null, solange das Spiel gerade schreibt oder der Speicher klemmt */
    private fun read(f: File, game: String): String? = try {
        // Vor Android 11 stellt AtomicFile beim Lesen die Sicherung wieder her. Mitten im Schreiben zerstörte das den neuen Stand.
        if (!busy(game)) AtomicFile(f).readFully().decodeToString() else if (old(f).exists()) null else f.readText()
    } catch (_: IOException) { null }

    /** Die Datei ist unlesbar oder weg. Dann kommt der zuletzt abgelegte Stand zurück, solange das Spiel noch nicht mit einem leeren angefangen hat. */
    private fun heal(kid: String, game: String, kind: SaveKind, f: File, at: Stamp?, base: Head?): Local {
        if (busy(game)) return Local.STUCK
        val from = base?.takeIf { core(it, kind) != null } ?: store.book.value.shelf(kid, game).heads.filter { core(it, kind) != null }.maxWithOrNull(NEWEST) ?: return Local.STUCK
        // Vielleicht lässt sich die alte Datei noch retten.
        if (at != null) try { f.copyTo(File(f.path + ".kaputt"), overwrite = true) } catch (_: IOException) { }
        if (!install(kid, game, f, at, from)) return Local.AGAIN
        if (seen[name(kid, game)]?.base != from.id) return Local.STUCK
        Log.i("MeinPlayer", "Spielstand für $game wiederhergestellt")
        return Local.FILED
    }

    /** Getrennt gebaut und doch dasselbe, oder am gewählten Stand weitergebaut: Dann gibt es nichts zu fragen. */
    private fun join(kid: String, game: String, kind: SaveKind) {
        val heads = store.book.value.shelf(kid, game).heads; val ids = heads.mapTo(HashSet()) { it.id }
        if (heads.size < 2 || compared[name(kid, game)] == ids) return
        val cores = heads.associate { h -> h.id to core(h, kind) }
        store.change { b -> b.shelf(kid, game) { s -> s.joined { cores[it.id] }.followed() } }
        compared[name(kid, game)] = ids
    }

    /** @return false: Inzwischen steht in der Datei etwas anderes */
    private fun install(kid: String, game: String, f: File, at: Stamp?, head: Head): Boolean {
        val text = store.text(head.sha) ?: return true
        synchronized(gate) {
            if (busy(game)) { close(game); return true }
            if (stamp(f) != at) return false
            folder.mkdirs()
            val file = AtomicFile(f); val out = file.startWrite()
            try { out.write(text.toByteArray()); file.finishWrite(out) } catch (e: IOException) { file.failWrite(out); throw e }
            // Endet die App genau hier, ist es danach zweimal derselbe Inhalt, und der fügt sich von selbst zusammen.
            store.base(kid, game, head); seen[name(kid, game)] = Seen(stamp(f), head.id)
        }
        return true
    }

    // ---- Eltern ----

    /** Mit [id] geht es überall weiter, auch wenn daran inzwischen weitergebaut wurde ([vv], siehe [chosen]). @return false: nichts entschieden */
    fun choose(kid: String, game: String, id: String, vv: Map<String, Long>? = null): Boolean {
        var done = false
        decide(kid, game) { s -> s.chosen(id, store.me, clock(), vv).also { done = it != s } }
        return done
    }
    fun fetchBack(kid: String, game: String, id: String) = decide(kid, game) { it.fetched(id, store.me, clock()) }
    fun drop(kid: String, game: String, id: String) = decide(kid, game) { it.dropped(id, clock()) }
    private fun decide(kid: String, game: String, by: (Shelf) -> Shelf) = synchronized(lock) {
        // Erst ablegen, was hier zuletzt gebaut wurde: Sonst stünde es gleich danach wieder zur Wahl.
        if (game in kinds) tidy(kid, game)
        store.change { b -> b.shelf(kid, game, by) }
        if (game in kinds) tidy(kid, game)
    }

    // ---- Profile ----

    /** Das Profil gibt es nicht mehr. */
    fun forget(kid: String) = synchronized(lock) { folder.listFiles().orEmpty().filter { "-$kid.txt" in it.name }.forEach { it.delete() }; seen.clear(); _big.update { all -> all.filterTo(HashSet()) { it.first != kid } } }

    /**
     * Beim Koppeln bekommen Profile neue Kennungen. Liegt unter der neuen schon ein Stand, bleiben beide: Der zweite steht danach im Spielbuch zur Wahl.
     * @param others benennt auch das Spielbuch um
     */
    fun rename(ids: Map<String, String>, others: () -> Unit) = synchronized(lock) {
        val meet = ids.values.distinct().flatMap { new -> kinds.keys.map { game -> Triple(new, game, (listOf(new) + ids.filterValues { it == new }.keys).distinct().filter { there(file(it, game)) }) } }.filter { it.third.size > 1 }
        val safe = meet.associateWith { (_, game, from) -> from.associateWith { kid ->
            val f = file(kid, game)
            try { enter(kid, game, kinds.getValue(game), f, stamp(f)).let { it == Local.FILED || it == Local.NOTHING } } catch (_: IOException) { false }
        } }
        val stay = meet.associateWith { (_, game, from) -> store.base(from.first(), game) }
        others()
        for (m in meet) {
            val (new, game, from) = m
            for (kid in from.drop(1)) file(kid, game).let { f -> if (safe.getValue(m).getValue(kid)) f.delete() else f.renameTo(File(folder, "${name(new, game)}.zweiter-$kid")) }
            store.base(new, game, stay[m])
        }
        for ((old, new) in ids) if (old != new) folder.listFiles().orEmpty().filter { "-$old.txt" in it.name }.forEach { f -> File(folder, f.name.replace("-$old.txt", "-$new.txt")).let { if (!it.exists()) f.renameTo(it) } }
        seen.clear(); compared.clear()
    }

    companion object { private val NEWEST = compareBy(Head::at, Head::id) }
}

// ---- Was die Eltern sehen ----

private fun Head.card(kind: SaveKind?) = SaveCard(id, by, at, line, kind != null && form > kind.form, vv)
private fun Spielbuch.cards(kids: List<String>, games: List<String>, kinds: Map<String, SaveKind>, of: (Shelf) -> List<Head>) =
    kids.flatMap { kid -> games.mapNotNull { game -> of(shelf(kid, game)).sortedWith(compareByDescending(Head::at).thenBy(Head::id)).map { it.card(kinds[game]) }.takeIf { it.isNotEmpty() }?.let { Choice(kid, game, it) } } }
/** Getrennt gebaut. */
internal fun Spielbuch.choices(kids: List<String>, games: List<String>, kinds: Map<String, SaveKind>) = cards(kids, games, kinds) { s -> s.heads.takeIf { it.size > 1 }.orEmpty() }
internal fun Spielbuch.kept(kids: List<String>, games: List<String>, kinds: Map<String, SaveKind>) = cards(kids, games, kinds) { it.aside }
/** Spiele, deren Stand aus einer neueren Fassung kommt: Hier geht es nur mit dem eigenen weiter. */
internal fun Spielbuch.newer(kids: List<String>, kinds: Map<String, SaveKind>) = kids.flatMap { kid -> kinds.keys.filter { game -> shelf(kid, game).heads.let { h -> h.size == 1 && h[0].form > kinds.getValue(game).form } }.map { kid to it } }

/** So lange nach dem letzten Abgleich zählt ein Gerät noch mit: Ferien gehen vorbei, ein ausgemustertes Handy kommt nie wieder. */
private const val RETIRED = 30L * 86_400_000
/** Geräte mit „Spielen“, die noch für sich zählen. Vor 4.0 gab es kein „Spielen“, am PC auch nicht, und die Fernbedienung hat keine Spiele. */
internal fun older(peers: List<Peer>, now: Long = System.currentTimeMillis()) = peers.filter { p ->
    val v = p.version.split('.', ' ').mapNotNull { it.toIntOrNull() }; val n = (v.getOrNull(0) ?: 0) * 100 + (v.getOrNull(1) ?: 0)
    p.book == 0 && n in 400..<408 && now - p.at < RETIRED && !p.name.startsWith("Fernbedienung")
}.map { it.name }

/** Was die Eltern wählen, geschieht neben dem Hauptfaden: Es liest und schreibt Dateien. */
internal class BookDesk(private val scope: CoroutineScope, private val keeper: Buchhalter, store: SpielbuchStore, kids: Flow<List<String>>, peers: Flow<List<Peer>>, kinds: Map<String, SaveKind>, private val alive: (String) -> Boolean) : SaveDesk {
    private val games = TITLES.keys.toList()
    private fun <T> list(of: Flow<List<T>>) = of.stateIn(scope, SharingStarted.Eagerly, emptyList())
    override val open = list(combine(store.book, kids) { b, all -> b.choices(all, games, kinds) })
    override val kept = list(combine(store.book, kids) { b, all -> b.kept(all, games, kinds) })
    override val lagging = list(peers.map { older(it) })
    override val stuck = list(combine(store.book, kids, keeper.big) { b, all, big -> big.map { Stuck(it.first, it.second, false) } + b.newer(all, kinds).map { Stuck(it.first, it.second, true) } })
    override fun busy(game: String) = alive(game)
    private fun work(what: () -> Unit) { scope.launch(Dispatchers.IO) { what() } }
    override suspend fun choose(kid: String, game: String, card: SaveCard) = scope.async(Dispatchers.IO) { keeper.choose(kid, game, card.id, card.vv) }.await()
    override fun fetchBack(kid: String, game: String, id: String) = work { keeper.fetchBack(kid, game, id) }
    override fun drop(kid: String, game: String, id: String) = work { keeper.drop(kid, game, id) }
}
