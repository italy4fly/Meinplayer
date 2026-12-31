package app.meinplayer.car

import app.meinplayer.core.Program
import app.meinplayer.draht.State
import app.meinplayer.playback.Guest
import app.meinplayer.playback.Lines
import app.meinplayer.playback.LocalSource
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.Status
import okhttp3.HttpUrl
import java.io.File
import java.security.SecureRandom

/** Was ein Ticket gerade abspielt. Gehört genau einem Titel in genau einem Profil und steht nur im Speicher. Ausser den Stücken lebt alles auf dem Hauptfaden. */
internal class Ride(@Volatile var item: Playable, val profile: String, val file: File?) {
    val ticket = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    lateinit var guest: Guest
    lateinit var lines: Lines

    // ---- Quellen, wie im PlaybackController ----

    var sources = emptyList<LocalSource>()
    var index = 0
    var retries = 0
    var worked = false
    var ever = false
    var startedAt = 0L
    var lostAt = 0L
    var playingSince = 0L
    var netSince = 0L
    /** Was der Anbieter zuletzt gesagt hat und ob sich damit etwas anfangen liess. */
    var http: Int? = null
    var format = false
    /** Es kam schon etwas vom Anbieter: Er zählt die Verbindung vielleicht noch. */
    @Volatile var ran = false

    // ---- Was die Auto-App meldet ----

    var at = 0L
    var duration = 0L
    var state = State.LOADING
    var heardAt = 0L
    val played get() = PlayState(item, when (state) { State.PLAYING -> Status.PLAYING; State.PAUSED -> Status.PAUSED; State.LOADING -> Status.LOADING }, null, at, duration)

    var programs = emptyList<Program>()
    var programsAt = 0L

    // ---- Stücke ----

    @Volatile var first = -1; private set
    @Volatile var hls = false; private set
    private var count = 0
    private val urls = LinkedHashMap<Int, HttpUrl>()
    private val numbers = HashMap<HttpUrl, Int>()

    /** Ein neuer Anlauf: Was vorher galt, gilt nicht mehr. @param url null bei einer Datei vom Handy */
    @Synchronized fun next(url: HttpUrl?, hls: Boolean): Int {
        urls.clear(); numbers.clear(); this.hls = hls
        first = ++count
        if (url != null) urls[first] = url
        return first
    }
    /** Dieselbe Adresse behält ihre Nummer, solange die Playlist sie nennt: Sonst lüde der Player einen Schlüssel immer wieder. */
    @Synchronized fun part(url: HttpUrl): Int = (numbers[url] ?: ++count).also { n ->
        numbers[url] = n; urls.remove(n); urls[n] = url
        while (urls.size > MOST) urls.keys.first { it != first }.let { old -> urls.remove(old)?.let(numbers::remove) }
    }
    @Synchronized fun url(part: Int) = urls[part]
    @Synchronized fun has(part: Int) = part in urls

    private companion object { const val MOST = 12_000 }
}
