package app.meinplayer.autoprobe

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Was die Seite im Auto vom Player braucht. Schmal gehalten, damit die Tests einen erfundenen Film einlegen können. */
interface Film {
    val playing: Boolean
    val positionMs: Long
    val size: String
    val dropped: Int
    fun open(positionMs: Long)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun close()
}

enum class Page { START, FILM, LOCKED }

/**
 * Ablauf auf der Anzeige im Auto. Es gibt nur zwei Wege, auf denen ein Film anläuft, [start] und [toggle],
 * und beide hängen an einem Fingertipp. Alles andere hält nur an.
 */
class Session(val film: Film, val lock: SpeedLock, private val store: Store) {
    var page by mutableStateOf(Page.START); private set
    var fill by mutableStateOf(false); private set
    /** Zweite Bildart (Textur statt eigener Bildebene), falls das Bild im Auto schwarz bleibt. */
    var texture by mutableStateOf(false); private set
    /** Liegt die Seite auf einer anderen Anzeige als der des Handys? Nur dort wacht Android Auto über das Fahren. */
    var inCar by mutableStateOf(true); private set
    var problem by mutableStateOf<String?>(null); private set
    val resumeMs get() = store.positionMs.takeIf { it >= 1_000 }

    /** Die Seite wird (wieder) sichtbar: Eine noch gültige GPS-Sperre gilt auch nach Schliessen und Öffnen. */
    fun shown() { lock.reopened(); page = if (lock.locked) Page.LOCKED else Page.START }

    /** Trennt sich das Auto, kann Android die Seite aufs Handy schieben. Dort sperrt Android Auto nicht, also läuft dort auch kein Film. */
    fun placed(onCarDisplay: Boolean) {
        if (inCar == onCarDisplay) return
        inCar = onCarDisplay
        store.log(if (inCar) "Seite liegt jetzt auf der Anzeige im Auto" else "Seite liegt auf dem Handy, hier läuft kein Film")
    }

    fun start(fromBeginning: Boolean = false, otherPicture: Boolean = false) {
        if (lock.locked || !inCar || page != Page.START) return
        if (otherPicture) texture = !texture
        problem = null
        val at = if (fromBeginning) 0 else store.positionMs
        store.log("Film gestartet bei ${clockText(at)}, Bildart ${if (texture) 2 else 1}")
        page = Page.FILM
        film.open(at)
    }

    fun toggle() {
        if (page != Page.FILM || lock.locked) return
        if (film.playing) { film.pause(); remember(); store.log("Pause von dir") } else { store.log("Weiter von dir"); film.play() }
    }

    fun skip(ms: Long) { if (page == Page.FILM) film.seekTo((film.positionMs + ms).coerceIn(0, FILM_MS - 1_000)) }
    fun changeFit() { fill = !fill; store.log(if (fill) "Bildgrösse: ausfüllen" else "Bildgrösse: einpassen") }

    /** Hält sofort an und merkt sich die Stelle; weiter geht es nur mit einem neuen Tipp auf der Startseite. */
    fun interrupt(reason: String) {
        if (page != Page.FILM) return
        shut(); page = Page.START
        store.log("Angehalten bei ${clockText(store.positionMs)}: $reason")
    }

    fun failed(what: String) {
        interrupt("Fehler $what"); problem = "Der Film liess sich nicht abspielen ($what)."
    }

    fun speed(kmh: Float) {
        lock.speed(kmh)
        if (!lock.locked || page == Page.LOCKED) return
        val running = page == Page.FILM
        if (running) shut()
        page = Page.LOCKED
        store.log("GPS-Sperre: Das Auto rollt" + if (running) ", angehalten bei ${clockText(store.positionMs)}" else "")
    }

    fun unlock() {
        if (page != Page.LOCKED || !lock.release()) return
        page = Page.START
        store.log("GPS-Sperre von dir aufgehoben, das Auto steht")
    }

    /** Stelle auch zwischendurch merken, falls die App ohne Vorwarnung beendet wird. */
    fun remember() { if (page == Page.FILM) store.savePosition(film.positionMs) }
    private fun shut() { film.pause(); store.savePosition(film.positionMs); film.close() }

    companion object { const val FILM_MS = 90_000L }
}

fun clockText(ms: Long) = "%d:%02d".format(ms / 60_000, ms / 1_000 % 60)
