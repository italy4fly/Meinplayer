package app.meinplayer.data

import app.meinplayer.core.Device
import kotlinx.serialization.Serializable

// „Wer schaut gerade?“: was sich die eigenen Geräte darüber sagen. Es geht nur an Geräte, die im Abgleich gemeldet haben, dass sie es verstehen.

/**
 * Was auf einem anderen Gerät läuft.
 * @param token steht für genau diese Wiedergabe, ohne sie zu verraten. Übernommen wird nur, was jemand auch gesehen und bestätigt hat.
 * @param title leer, wenn es niemand wissen soll; dann fehlen auch alle übrigen Angaben dazu
 */
@Serializable
data class Now(
    val token: String, val title: String = "", val detail: String = "",
    /** Kennung wie bei den Favoriten. Dieselbe gilt auf allen Geräten, solange sie denselben Anbieter haben. */
    val key: String = "", val series: Int = 0,
    /** Nur beim Rückblick: Beginn und Ende der Sendung. */
    val start: Long = 0, val end: Long = 0, val serverStart: String? = null,
    val live: Boolean = false, val position: Long = 0, val paused: Boolean = false,
    /** Belegt gerade einen Zugang. Lange Pausiertes tut das nicht. */
    val streaming: Boolean = true,
    /** Kennung des Zugangs, kein Name. */
    val line: String? = null,
    /** Der Fernseher, falls von dort aus übertragen wird. */
    val on: String? = null,
) {
    /** Alles von aussen auf ein vernünftiges Mass. */
    internal fun tidy() = copy(
        token = token.take(64), title = title.line(), detail = detail.line(), key = key.take(200), serverStart = serverStart?.take(40),
        position = position.coerceIn(0, 24 * 3_600_000L), line = line?.take(64), on = on?.line(),
    )
}

internal fun String.line() = replace(Regex("\\s+"), " ").trim().take(120)

/**
 * Eine Frage an ein anderes Gerät.
 * @param to Kennung des gemeinten Geräts: Adressen im Heimnetz wechseln, und niemand anderes soll sich angesprochen fühlen
 * @param stop dann soll genau diese Wiedergabe enden, siehe [Now.token]
 * @param child es fragt ein Kinderprofil
 * @param place wo es weitergeht, etwa „dem Handy“
 */
@Serializable
data class Ask(val to: String, val stop: String? = null, val child: Boolean = false, val place: String = "")

/**
 * @param known unterscheidet die Antwort von allem, was ein älteres Gerät hier schreiben könnte
 * @param now was läuft; null = nichts. Nach dem Übergeben der Stand beim Anhalten.
 */
@Serializable
data class Reply(val known: Int = 0, val id: String = "", val now: Now? = null, val done: Boolean = false)

/** Beantwortet Fragen anderer Geräte. Kommt von irgendeinem Faden. */
fun interface Watch { suspend fun answer(ask: Ask, from: Device): Reply }

/** Ein Gerät, auf dem gerade etwas läuft. */
data class Elsewhere(val id: String, val name: String, val now: Now)

/** Wie es ausging, ein anderes Gerät um seinen Platz zu bitten. */
sealed interface Handover {
    /** Dort ist Schluss, oder es war schon vorher Schluss. @param now der Stand beim Anhalten, falls bekannt */
    data class Free(val now: Now?) : Handover
    /** Dort läuft inzwischen etwas anderes. Darüber hat niemand entschieden, also läuft es weiter. */
    data class Changed(val now: Now) : Handover
    data object Silent : Handover
}
