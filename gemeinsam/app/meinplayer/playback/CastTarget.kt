package app.meinplayer.playback

import app.meinplayer.data.Tv
import kotlinx.coroutines.flow.StateFlow

data class CastState(
    val status: Status = Status.IDLE,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val notice: String? = null,
    val error: String? = null,
    /** Der Anbieter hat den Stream unterwegs ausdrücklich abgelehnt. */
    val refused: Boolean = false,
    /** Der Anbieter hat ihn herausgegeben, nur abspielen liess er sich nicht. */
    val served: Boolean = false,
)

/** Was der Fernseher beim Verbinden schon abspielt. @param owner Profil, das es gestartet hat (zufällige Kennung, kein Name)  @param line über welchen Zugang, ebenfalls nur eine Kennung */
data class RemoteMedia(val key: String?, val title: String, val art: String?, val isLive: Boolean, val owner: String? = null, val line: String? = null)

/** Der Fernseher aus Sicht der Wiedergabesteuerung. Als Interface, damit sich die Steuerung ohne Chromecast testen lässt. */
interface CastTarget {
    interface Listener {
        fun onConnected(running: RemoteMedia?)
        /** Der Fernseher meldet erst nach dem Verbinden, was er schon abspielt. */
        fun onRemoteMedia(running: RemoteMedia)
        fun onDisconnected(lastPositionMs: Long)
        fun onFinished()
        fun onStoppedOnDevice()
        fun onSourceChosen(source: CastSource)
        /** [CastTarget.select] hat es nicht geschafft. @param reason verständlich für den Nutzer */
        fun onConnectFailed(reason: String)
    }

    var listener: Listener?
    val available: StateFlow<Boolean>
    val device: StateFlow<String?>
    val state: StateFlow<CastState>
    val workedRoute: Route?

    /** Fernseher und andere Google-Geräte im WLAN, solange [discover] eingeschaltet ist. */
    val found: StateFlow<List<Tv>>
    fun discover(on: Boolean)
    /** Ohne Auswahldialog mit diesem Gerät verbinden. Meldet sich über onConnected oder onConnectFailed. */
    fun select(tv: Tv)

    /**
     * @param line Zugang dahinter, falls es mehrere gibt
     * @param quick Lehnt der Anbieter ab, nicht jeden Weg probieren, sondern gleich aufgeben: Es gibt noch andere Zugänge. Danach folgt [load] oder [giveUp].
     */
    fun load(item: Playable, sources: List<CastSource>, startMs: Long, owner: String, line: String? = null, quick: Boolean = false)
    /** Nach einem Fehler: Es kommt kein weiterer Versuch. */
    fun giveUp() = Unit
    fun setPlaying(play: Boolean)
    fun seekTo(positionMs: Long)
    fun stop()
    fun disconnect()
    /** Der Schlummer-Timer läuft: Bis er fertig ist, muss die App am Leben bleiben, auch wenn der Film vorher endet. Nur einschalten, solange die App sichtbar ist. */
    var timer: Boolean get() = false; set(_) {}
    fun refreshPosition()
    var volume: Float
    var muted: Boolean
    /** Hat das Gerät seine Lautstärke schon gemeldet? Vorher heißt 0 nichts. */
    val volumeKnown: Boolean get() = true
    /** Lauter oder leiser. Wer die Lautstärke verstellt, will etwas hören: Stumm gilt dann nicht mehr. */
    fun louder(by: Float) { if (muted) muted = false; volume += by }
    /** Die Tasten regeln den Fernseher direkt. Ist die Box selbst fast stumm, bliebe er bei jeder Lautstärke still: Dann kommt sie beim Lauterstellen mit. */
    fun follow(by: Float) { if (by > 0 && (muted || volume < 0.3f)) louder(by) }
}
