package app.meinplayer

import app.meinplayer.core.Credentials
import app.meinplayer.core.HomeLink
import app.meinplayer.data.LoginStore
import app.meinplayer.data.SpielbuchStore
import app.meinplayer.data.Sync
import app.meinplayer.data.Ten
import app.meinplayer.data.Timed
import app.meinplayer.data.Used
import app.meinplayer.data.UserStore
import app.meinplayer.data.Vault
import app.meinplayer.data.built
import app.meinplayer.data.chosen
import app.meinplayer.data.kid
import app.meinplayer.data.shelf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.net.ServerSocket
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Ein zweites Gerät für die Gerätetests. Liest Befehle von der Eingabe und schreibt auf, was sich ändert.
 * Es ist ein altes Gerät ohne Spielbuch, bis der Befehl „spielbuch an“ kommt. Danach bleibt es im selben Ordner eines mit Spielbuch.
 */
fun main(args: Array<String>) {
    val dir = File(args[0]).apply { mkdirs() }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val user = UserStore(dir, scope)
    val logins = LoginStore(Vault(dir)).also { it.open() }
    fun say(s: String) { println(s); System.out.flush() }
    val own = File(dir, "spielbuch.json")
    var book: SpielbuchStore? = null
    var ears: Job? = null
    /** Was für das jetzige Spielbuch lauscht. */
    var pages: Job? = null
    /** Eine Zeile je Kind und Spiel. Die Prüfsumme ist die der Spieldatei, wie `sha256sum` sie nennt. */
    fun show(b: SpielbuchStore) = user.family.value.children.forEach { c ->
        val k = b.book.value.kid(c.id)
        say("SPIELBUCH ${c.name} GRENZE ${k.limit?.value} ZEIT ${k.used.values.filter { it.day == today() }.sumOf { it.ms } / 60_000} ZEHN ${k.ten?.day == today()} STAENDE ${k.saves.mapValues { "${it.value.heads.size}+${it.value.aside.size}" }}")
    }
    fun open(): Sync {
        val b = if (own.exists()) book ?: SpielbuchStore(dir, ::say).also { b -> val own = Job(scope.coroutineContext[Job]); pages = own; b.follow(user, CoroutineScope(scope.coroutineContext + own)); book = b } else null
        val sync = Sync(dir, user, scope, args[1], canHost = true, logins = logins, version = if (b == null) "3.2" else "4.8", log = ::say, book = b)
        ears = scope.launch {
            launch { sync.code.collect { say("CODE ${it ?: "-"}") } }
            launch { sync.peers.collect { p -> if (p.isNotEmpty()) say("GERAETE ${p.joinToString { "${it.name} ${it.host}:${it.port} ${it.at}" }}") } }
            if (b != null) launch { b.book.collect { show(b) } }
        }
        sync.start()
        return sync
    }
    scope.launch { user.family.collect { f -> say("FAVORITEN ${f.active.data.favorites} WEITER ${f.active.data.progress.keys} PROFILE ${f.profiles.map { it.name }}") } }
    scope.launch { logins.ring.collect { r -> say("ZUGAENGE ${r?.usable?.map { it.credentials!!.username }} TEILEN ${r?.share}") } }
    var sync = open()
    /** Mit Spielbuch und für ein Kind, das es hier gibt. */
    fun with(name: String, work: (SpielbuchStore, String) -> Unit) {
        val b = book; val kid = user.family.value.children.firstOrNull { it.name == name }
        if (b == null) say("FEHLER kein Spielbuch") else if (kid == null) say("FEHLER kein Kind $name") else work(b, kid.id)
    }
    while (true) {
        val line = (readlnOrNull() ?: break).split(' ', limit = 2)
        when (line[0]) {
            "name" -> user.editProfile(user.active.id) { it.copy(name = line[1]) }
            "favorit" -> user.toggleFavorite(line[1])
            // Benutzername, Passwort und Server, dann auf alle Geräte verteilen.
            "zugang" -> line[1].split(' ').let { (u, p, s) -> logins.put(Credentials(s, u, p)); logins.share(true) }
            "code" -> sync.host()
            // Das andere Gerät zeigt den Code. Wer hier schaut, ist dort das erste erwachsene Profil.
            "verbinden" -> scope.launch {
                try {
                    val i = sync.knock(line[1])
                    sync.join(i, mapOf(user.active.id to i.shared.profiles.first { !it.child }.id))
                    say("VERBUNDEN mit ${i.from}")
                } catch (e: Sync.JoinException) { say("VERBUNDEN nicht: ${e.message}") }
            }
            "jetzt" -> scope.launch { say("ERREICHT ${sync.now()}") }
            // „kind Mia“: ein Kinderprofil, das es nur hier gibt
            "kind" -> if (user.family.value.children.none { it.name == line[1] }) user.addProfile(line[1], 1, child = true)
            // „spielbuch an“: wie nach dem Update auf 4.8. Kennung und Kopplung bleiben. „spielbuch leer“: Es ist verloren gegangen, und dieses Gerät fängt ohne einen Stand neu an.
            "spielbuch" -> if (line[1] == "leer" || !own.exists()) {
                sync.stopAndWait()
                ears?.cancel()
                if (line[1] == "leer") { pages?.cancel(); book?.flush(); book = null; own.delete(); File(dir, "spielbuch").deleteRecursively() }
                own.writeText("""{"me":"${if (line[1] == "leer") "neu" + System.currentTimeMillis() % 1_000_000 else "gegenstelle"}"}""")
                sync = open()
                say("SPIELBUCH ${line[1]}")
            }
            // „stand Mia klotzhafen /pfad/stand.txt“: hier weitergebaut. Mit „getrennt“ am Ende so, als hätte dieses Gerät vom letzten Stand nie erfahren.
            "stand" -> line[1].split(' ').let { p ->
                with(p[0]) { b, kid ->
                    val text = File(p[2]).readText()
                    val from = if (p.getOrNull(3) == "getrennt") null else b.book.value.shelf(kid, p[1]).heads.maxByOrNull { it.at }
                    val sha = b.put(text)
                    b.change { it.shelf(kid, p[1]) { s -> s.built(from, if (p.getOrNull(3) == "getrennt") "getrennt" else b.me, System.currentTimeMillis(), sha, args[1], 1, "Von der Gegenstelle") } }
                    say("STAND $sha")
                }
            }
            // „zeit Mia 15“: so viele Minuten wurde heute hier gespielt. „zeit Mia zehn“: heute noch 10 Minuten. „zeit Mia grenze 45“
            "zeit" -> line[1].split(' ').let { p ->
                with(p[0]) { b, kid ->
                    b.change { book ->
                        book.kid(kid) { k ->
                            when (p[1]) {
                                "zehn" -> k.copy(ten = Ten(b.later(k.ten?.mark), today()))
                                "grenze" -> k.copy(limit = Timed(p[2].toInt(), b.later(k.limit?.mark)))
                                else -> k.copy(used = k.used + (b.me to Used((k.used[b.me]?.n ?: 0) + 1, today(), p[1].toLong() * 60_000)))
                            }
                        }
                    }
                }
            }
            // „waehle Mia klotzhafen“: Stehen mehrere offen, geht es mit dem jüngsten weiter, als hätten die Eltern hier gewählt.
            "waehle" -> line[1].split(' ').let { (name, game) ->
                with(name) { b, kid ->
                    b.change { it.shelf(kid, game) { s -> s.chosen(s.heads.maxByOrNull { h -> h.at }?.id.orEmpty(), b.me, System.currentTimeMillis()) } }
                    say("GEWAEHLT $game")
                }
            }
            // „zeige Mia klotzhafen“: jeder Stand mit Prüfsumme und Herkunft
            "zeige" -> line[1].split(' ').let { (name, game) ->
                with(name) { b, kid ->
                    show(b)
                    val s = b.book.value.shelf(kid, game)
                    say("ZEIGE $game OFFEN ${s.heads.map { "${it.sha} ${it.by} (${it.line})" }} AUFGEHOBEN ${s.aside.map { "${it.sha} ${it.by} (${it.line})" }} GELOESCHT ${s.dropped.size}")
                }
            }
        }
    }
    kotlin.system.exitProcess(0)
}

/** Wie in der App: Ein neuer Tag beginnt um 4 Uhr. */
private fun today() = LocalDate.from(LocalDateTime.now().minusHours(4)).toEpochDay()

/** Erst wenn der Anschluss frei ist, darf der nächste Abgleich beginnen. Beim Emulator gehört er schon dem Rechner; dann reicht die Wartezeit. */
private fun Sync.stopAndWait() {
    stopHosting(); stop()
    for (n in 0 until 30) { Thread.sleep(200); if (runCatching { ServerSocket(HomeLink.PORT).close() }.isSuccess) return }
}
