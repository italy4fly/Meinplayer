package app.meinplayer.playback

import app.meinplayer.THIS_DEVICE
import app.meinplayer.core.Account

/** Antworten, mit denen Anbieter einen Stream ablehnen, meist weil der Zugang schon woanders benutzt wird. */
fun refuses(http: Int?) = http == 401 || http == 403 || http == 429 || http == 458 || http == 509

/** Sagt verständlich, warum etwas nicht läuft. @param http Antwort des Servers  @param format das Gerät kann es nicht abspielen */
fun trouble(item: Playable, http: Int?, format: Boolean, account: Account?): String {
    val max = account?.maxConnections
    return when {
        http != null && http in 401..403 && account?.expiresAt?.let { it < System.currentTimeMillis() / 1000 } == true -> "Dein Abo ist abgelaufen."
        refuses(http) ->
            "Der Anbieter lehnt den Stream ab." + if (max != null) " Dein Zugang erlaubt $max gleichzeitige${if (max == 1) "n Stream" else " Streams"} – läuft er noch woanders?" else " Läuft er noch auf einem anderen Gerät?"
        http == 404 || http == 410 -> if (item.isLive) "Dieser Sender ist beim Anbieter gerade offline." else "Diese Datei gibt es beim Anbieter nicht mehr."
        http != null -> "Der Server des Anbieters hat gerade ein Problem (Fehler $http)."
        format -> "Dieses Format kann $THIS_DEVICE nicht abspielen."
        item.isLive -> "Der Sender sendet gerade nichts oder deine Verbindung ist zu langsam."
        else -> "Keine Verbindung. Prüfe dein Internet und versuche es erneut."
    }
}
