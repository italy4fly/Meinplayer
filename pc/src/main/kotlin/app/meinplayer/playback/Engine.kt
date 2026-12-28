package app.meinplayer.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.StateFlow

/** @param id Kennung in VLC */
data class Track(val id: Int, val label: String, val language: String?)

data class TrackList(val audio: List<Track> = emptyList(), val audioId: Int = -1, val text: List<Track> = emptyList(), val textId: Int = -1)

/** Das letzte Bild des Videos. VLC schreibt es von seinem eigenen Faden aus, gezeichnet wird es von der Oberfläche. */
class Picture {
    private val lock = Any()
    private var pixels = ByteArray(0)
    var width = 0; private set
    var height = 0; private set
    /** Zählt die Bilder; 0 heißt, es gibt noch keines. */
    var count by mutableLongStateOf(0L); private set

    /** Breite zu Höhe, wie es gemeint ist: Ältere Sender schicken schmale Bildpunkte, die erst in die Breite gezogen 16:9 ergeben. 0 = noch unbekannt */
    var shape by mutableFloatStateOf(0f)

    fun <T> write(w: Int, h: Int, fill: (ByteArray) -> T) {
        synchronized(lock) {
            if (pixels.size != w * h * 4) pixels = ByteArray(w * h * 4)
            width = w; height = h
            fill(pixels)
            count++
        }
    }

    fun <T> read(use: (ByteArray, Int, Int) -> T): T? = synchronized(lock) { if (count == 0L || width == 0) null else use(pixels, width, height) }

    fun clear() { synchronized(lock) { width = 0; height = 0; pixels = ByteArray(0); count = 0 }; shape = 0f }
}

/** Spielt einen Stream ab. Als Schnittstelle, damit sich die Steuerung ohne VLC testen lässt. Alle Aufrufe kehren sofort zurück. */
interface Engine {
    interface Listener {
        /** @param percent 100 = es läuft */
        fun onBuffering(percent: Float)
        fun onPlaying()
        fun onPaused()
        fun onTime(ms: Long)
        fun onLength(ms: Long)
        fun onEnd()
        fun onError()
    }

    /** Meldungen kommen auf dem Hauptfaden und nur zu dem Stream, der zuletzt geöffnet wurde. */
    var listener: Listener?
    val picture: Picture
    /** null = geht; sonst warum nicht */
    val broken: StateFlow<String?>
    val tracks: StateFlow<TrackList>

    /** Schließt zuerst den laufenden Stream vollständig: Viele Anbieter erlauben nur einen. */
    fun open(url: String, startMs: Long, live: Boolean)
    fun close()
    fun pause(on: Boolean)
    /** @param of Länge des Ganzen, falls der Stream sie nicht selbst nennt */
    fun seek(ms: Long, of: Long)
    fun volume(percent: Int, muted: Boolean)
    fun audio(id: Int)
    /** @param id -1 = keine Untertitel */
    fun subtitles(id: Int)
    fun release()
}
