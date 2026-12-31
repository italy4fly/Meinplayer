package app.meinplayer.playback

/**
 * Was MeinPlayer Auto gerade über dieses Handy abspielt. Am Handy selbst läuft dann nichts.
 * @param streaming belegt den Zugang; falsch bei einer Datei vom Gerät
 * @param end sofort Schluss: Stelle merken und die Verbindung schliessen, bevor der Aufruf zurückkehrt
 */
class Guest(val item: Playable, val streaming: Boolean, val end: (Leave) -> Unit) {
    /** Warum es im Auto aufhört. */
    enum class Leave { PHONE, PROFILE, LOGGED_OUT, ELSEWHERE }
}
