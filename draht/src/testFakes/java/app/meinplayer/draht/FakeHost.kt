package app.meinplayer.draht

import android.os.ParcelFileDescriptor
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Eine erfundene Haupt-App für die Tests der Auto-App: eine Familie, Serien, Filme und Sender aus dem Nichts. Sie hält sich an [HostRules] wie die echte.
 * Zum Stören: [refuse], [refuseAgain], [cut], [home], [end]. Zum Nachsehen: [calls], [stopped], [reports], [mostAtOnce].
 */
class FakeHost(
    /** Was ein Film oder eine Folge enthält; der Testfilm dauert 90 Sekunden. */
    var film: ByteArray = FakeHost::class.java.getResourceAsStream("/testfilm.mp4")!!.use { it.readBytes() },
    /** Was ein Sender schickt. Danach bleibt die Leitung offen und stumm, wie bei einem hängenden Anbieter. */
    var stream: ByteArray = ByteArray(200_000) { (it * 7).toByte() },
) : Host {
    val adult = Who("p1", "Ich"); val kid = Who("p2", "Mia", child = true, color = 2)
    var home = Home(
        Phase.READY, who = adult, series = true, movies = true, live = true, phone = true, children = listOf(kid),
        resume = listOf(
            Item("series:7", "Dunkle Wasser", "S1 F2 · noch 23 Min.", .4f, picture = true, phone = true), Item("movie:55", "Der lange Weg nach Hause", "noch 58 Min.", .3f, picture = true),
            Item("series:8", "Die Leute vom Bergdorf und ihre ganz unglaublichen Nachbarn", "Nächste Folge", .97f, picture = true),
        ),
    )
    var rows: (Area) -> Rows = { area -> Rows(when (area) {
        Area.SERIES -> listOf(Row("Weiterschauen", home.resume.filter { it.key.startsWith("series:") }), Row("Neue Serien & Folgen", (7..18).map(::series)))
        Area.MOVIES -> listOf(Row("Weiterschauen", home.resume.filter { it.key.startsWith("movie:") }), Row("Neue Filme", (50..69).map(::movieItem)))
        Area.PHONE -> listOf(Row("Serien", listOf(series(7).copy(phone = true))), Row("Filme", listOf(movieItem(56).copy(phone = true))))
    }) }
    /** Je Staffel so viele Folgen. */
    var perSeason = 12
    var channelCount = 90
    var programs = true

    // ---- Stören ----

    /** Antwort auf die nächsten [start]; danach geht es wieder. */
    val refuse = ArrayDeque<No>()
    val refuseAgain = ArrayDeque<No>()
    /** Die nächsten [open] scheitern so. */
    val refuseOpen = ArrayDeque<Why>()
    /** Nach so vielen Bytes reisst die Leitung einmal ab. */
    var cut: Pair<Int, Why>? = null
    /** Gibt es statt eines fortlaufenden Stroms eine Playlist? */
    var hls = false

    // ---- Nachsehen ----

    val calls = CopyOnWriteArrayList<String>()
    data class Stop(val ticket: String?, val at: Long, val duration: Long, val finished: Boolean)
    val stopped = CopyOnWriteArrayList<Stop>()
    val reports = CopyOnWriteArrayList<Triple<Long, Long, State>>()
    private val open = AtomicInteger(); private val most = AtomicInteger()
    val openNow get() = open.get()
    val mostAtOnce get() = most.get()
    var ticket: String? = null; private set

    private var ear: Ear? = null
    private var count = 0
    @Volatile private var running: Wish? = null
    private var part = 0
    @Volatile private var pipe: Pump? = null

    /** Schluss von aussen, etwa weil am Handy etwas anfing. */
    fun end(no: No) { val old = synchronized(this) { ticket.also { shut() } } ?: return; ear?.ended(old, no) }
    fun changed() { ear?.changed() }

    override fun hello(protocol: Int, ear: Ear): Hello { calls += "hello"; this.ear = ear; return Hello(Draht.PROTOCOL, Draht.OLDEST) }
    override fun home(): Home { calls += "home"; return home }
    override fun rows(area: Area): Rows { calls += "rows $area"; return rows.invoke(area) }
    override fun movie(id: Int): Film { calls += "movie $id"; return if (id !in 50..69) Film(text = GONE.text) else Film(movieItem(id), "2019 · Drama · 1 Std. 52 Min.", "Nach vielen Jahren kehrt sie in das Tal zurück, in dem alles begann. Niemand hat auf sie gewartet.", if (id == 55) 2_520_000 else 0) }
    override fun episodes(series: Int, season: Int, from: Int, phone: Boolean): Episodes {
        calls += "episodes $series $season $from" + if (phone) " phone" else ""
        if (series !in 7..18) return Episodes(text = GONE.text)
        if (phone) return Episodes(series(series), listOf(1), 1, episodes = (1..perSeason).map { episode(series, 1, it) }.filter { it.phone }, next = episode(series, 1, 2).key, phone = true)
        val s = if (season < 0) 1 else season; val all = (1..perSeason).map { episode(series, s, it) }; val start = if (season < 0) 0 else from
        return Episodes(series(series), listOf(1, 2, 3), s, start, all.size > start + Draht.EPISODES, all.drop(start).take(Draht.EPISODES), episode(series, 1, 2).key)
    }
    override fun channels(group: String?, from: Int): Channels {
        calls += "channels $group $from"
        val mine = group == null || group == "mine"; val all = if (mine) (0 until 7).map(::channel) else (0 until channelCount).map(::channel)
        return Channels(listOf(Group("mine", "Meine Sender"), Group("all", "Alle"), Group("c2", "Doku")), if (mine) "mine" else group!!, from, all.size > from + Draht.CHANNELS, all.drop(from).take(Draht.CHANNELS))
    }
    override fun picture(key: String, width: Int): ParcelFileDescriptor? = null.also { calls += "picture $key" }

    @Synchronized
    override fun start(wish: Wish): Start {
        calls += "start ${wish.key}"
        shut()
        refuse.removeFirstOrNull()?.let { return Start(no = it) }
        if (title(wish) == null) return Start(no = GONE)
        running = wish; ticket = "%032x".format(++count); part = 0
        return Start(play(wish))
    }

    @Synchronized
    override fun again(ticket: String, at: Long, hitch: Hitch): Start {
        calls += "again $hitch"
        val wish = running
        if (ticket != this.ticket || wish == null) return Start(no = OLD)
        pipe?.close()
        refuseAgain.removeFirstOrNull()?.let { if (!it.soon) shut(); return Start(no = it) }
        part += 100
        return Start(play(wish.copy(at = at)))
    }

    private val turn = Any()

    /** Wie die echte Haupt-App: Die Stücke einer Playlist warten aufeinander, denn der Player holt sie nebeneinander. Alles andere schliesst zuerst das alte. Gewartet wird ohne Schloss, sonst käme [stop] nicht dazwischen. */
    override fun open(ticket: String, part: Int, position: Long, length: Long): Source {
        if (!hls || running?.key?.startsWith("live:") != true) return serve(ticket, part, position, length)
        return synchronized(turn) { val until = System.nanoTime() + 10_000_000_000; while (pipe?.closed == false && System.nanoTime() < until) Thread.sleep(2); serve(ticket, part, position, length) }
    }

    @Synchronized
    private fun serve(ticket: String, part: Int, position: Long, length: Long): Source {
        calls += "open $part $position"
        val wish = running
        if (ticket != this.ticket || wish == null || part !in this.part until this.part + 100) return Source(null, why = Why.STOPPED)
        pipe?.close()
        refuseOpen.removeFirstOrNull()?.let { return Source(null, why = it) }
        val live = wish.key.startsWith("live:")
        val all = if (!live) film else if (hls && part == this.part) playlist(ticket).toByteArray() else stream
        val end = if (length < 0) all.size else minOf(all.size.toLong(), position + length).toInt()
        val rest = all.copyOfRange(minOf(position, end.toLong()).toInt(), end)
        val endless = live && !hls
        return TestPipe.create().let { (read, write) -> pipe = Pump(write, rest, endless, cut.also { cut = null }); Source(read, if (endless) -1 else rest.size.toLong()) }
    }

    @Synchronized
    override fun report(ticket: String, at: Long, duration: Long, state: State): Go {
        if (ticket != this.ticket) return Go(OLD)
        reports += Triple(at, duration, state)
        return if (running!!.key.startsWith("live:")) channel(0).let { Go(now = it.now, next = it.next) } else Go()
    }

    @Synchronized
    override fun stop(ticket: String?, at: Long, duration: Long, finished: Boolean) { calls += "stop"; stopped += Stop(ticket, at, duration, finished); if (ticket == null || ticket == this.ticket) shut() }

    @Synchronized
    override fun child(profile: String): Home { calls += "child $profile"; if (home.children.any { it.id == profile }) { shut(); home = home.copy(who = kid, children = emptyList(), live = false, resume = home.resume.take(1)) }; return home }

    private fun shut() { pipe?.close(); pipe = null; ticket = null; running = null }

    private fun play(w: Wish): Play {
        val live = w.key.startsWith("live:"); val c = if (live) channel(number(w.key)) else null
        val e = if (w.key.startsWith("series:")) episode(number(w.key), 1, 2) else if (w.key.startsWith("episode:")) episode(w.series, number(w.key) / 100 % 10, number(w.key) % 100) else null
        return Play(
            ticket!!, part, if (live && hls) Form.HLS else Form.PLAIN, live, if (live) 0 else w.at ?: if (e?.number == 2 || w.key == "movie:55") 20_000 else 0, e?.key ?: w.key, if (e == null) 0 else w.series.takeIf { it > 0 } ?: number(w.key),
            title(w)!!, e?.let { "S1 F${it.number} · ${it.title}" }, after = e?.takeIf { it.number < perSeason }?.let { episode(w.series.takeIf { s -> s > 0 } ?: number(w.key), 1, it.number + 1) }, now = c?.now, next = c?.next,
        )
    }

    private fun number(key: String) = key.substringAfter(':').removePrefix("s").toIntOrNull() ?: -1
    private fun title(w: Wish): String? = number(w.key).let { n -> when (w.key.substringBefore(':')) {
        "movie" -> movieItem(n).title.takeIf { n in 50..69 }
        "series" -> series(n).title.takeIf { n in 7..18 }
        "episode" -> series(w.series).title.takeIf { w.series in 7..18 && n / 1000 == w.series }
        "live" -> channel(n).name.takeIf { n in 0 until channelCount }
        else -> null
    } }

    private fun series(id: Int) = home.resume.firstOrNull { it.key == "series:$id" } ?: Item("series:$id", listOf("Nordlicht", "Die Bäckerei", "Hafenwache", "Sturmzeit")[id.mod(4)] + " $id", "20${id + 5}", picture = true)
    private fun movieItem(id: Int) = home.resume.firstOrNull { it.key == "movie:$id" } ?: Item("movie:$id", listOf("Sommerregen", "Der alte Leuchtturm", "Zwei Tage im März", "Gipfel")[id.mod(4)] + " $id", "20${id - 45}", picture = true)
    private fun episode(series: Int, season: Int, n: Int) = Episode("episode:${series * 1000 + season * 100 + n}", n, "Folge $n", if (n == 1) "gesehen" else if (n == 2) "noch 23 Min." else "45 Min.", n == 1, if (n == 2) .4f else null, phone = n <= 3)
    private fun channel(i: Int): Channel {
        val now = System.currentTimeMillis() / 1000 / 3600 * 3600
        return Channel("live:s$i", listOf("Alpenblick", "Kanal Nord", "Eins Plus", "Doku Welt")[i.mod(4)] + " $i", favorite = i < 3, now = Show("Die Reportage vom See", now, now + 3600).takeIf { programs }, next = Show("Abendnachrichten", now + 3600, now + 4500).takeIf { programs })
    }
    private fun playlist(ticket: String) = "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:0\n" + (1..3).joinToString("") { "#EXTINF:4.0,\n${Draht.address(ticket, part + it)}\n" }

    /** Füllt eine Leitung, bis alles draussen ist oder jemand sie schliesst. */
    private inner class Pump(private val to: ParcelFileDescriptor, bytes: ByteArray, endless: Boolean, cut: Pair<Int, Why>?) {
        @Volatile var closed = false; private set
        init {
            most.accumulateAndGet(open.incrementAndGet(), ::maxOf)
            thread(isDaemon = true) {
                try {
                    val out = java.io.FileOutputStream(to.fileDescriptor); var at = 0; val end = minOf(bytes.size, cut?.first ?: Int.MAX_VALUE)
                    while (at < end) { val n = minOf(8_192, end - at); out.write(bytes, at, n); at += n }
                    if (cut != null) close(cut.second) else if (!endless) close(null)
                } catch (_: IOException) { close(null) }
            }
        }
        /** @param why null = in Ordnung zu Ende */
        @Synchronized fun close(why: Why? = Why.STOPPED) { if (closed) return; closed = true; open.decrementAndGet(); try { if (why == null) to.close() else to.closeWithError(why.name) } catch (_: IOException) { } }
    }

    companion object {
        val GONE = No(Why.NOT_ALLOWED, "Das gibt es hier nicht.")
        val OLD = No(Why.STOPPED)
    }
}
