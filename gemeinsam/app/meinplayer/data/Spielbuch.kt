package app.meinplayer.data

import kotlinx.serialization.Serializable

// Das Spielbuch: Spielstände, Spielzeit, Kinderradio und was sonst seit 4.8 auf allen Geräten gleich ist.
// Es reist für sich, neben den Profilen: Ältere Geräte liessen neue Felder bei den Profilen fallen und glichen sich dann ohne Ende ab.

/** @param mark wann zuletzt geändert, siehe [SpielbuchStore.later]. Der jüngere Wert gilt, bei Gleichstand der strengere. */
@Serializable
data class Timed<T>(val value: T, val mark: Long)

/** @param kids nach der Kennung des Kinderprofils  @param people nach der Kennung eines Erwachsenen-Profils */
@Serializable
data class Spielbuch(val kids: Map<String, KidBook> = emptyMap(), val people: Map<String, Personal> = emptyMap())

/**
 * Alles rund ums Spielen eines Kindes. Spiele und Sender, die dieses Gerät nicht kennt, bleiben stehen und gehen weiter.
 * @param limit Minuten am Tag  @param shown je Spiel: zu sehen?  @param counts je Spiel: verbraucht es Spielzeit?
 * @param used je Gerät, wie viel dort gespielt wurde; der Schlüssel ist [SpielbuchStore.me]
 * @param ten „Heute noch 10 Minuten“
 * @param saves je Spiel
 */
@Serializable
data class KidBook(
    val limit: Timed<Int>? = null, val shown: Map<String, Timed<Boolean>> = emptyMap(), val counts: Map<String, Timed<Boolean>> = emptyMap(),
    val radio: Timed<Boolean>? = null, val stations: Map<String, Timed<Boolean>> = emptyMap(), val lastStation: Timed<String>? = null,
    val used: Map<String, Used> = emptyMap(), val ten: Ten? = null, val saves: Map<String, Shelf> = emptyMap(),
)

/**
 * Was auf einem Gerät gespielt wurde. Nur dieses Gerät schreibt es.
 * @param n zählt jede Änderung; die höchste Zahl gilt, nicht der jüngste Tag: So heilt ein falsches Datum von selbst
 * @param ten von welchem [Ten.mark] dieses Gerät weiss  @param base so viel war dort schon gespielt, als es davon erfuhr
 */
@Serializable
data class Used(val n: Long, val day: Long, val ms: Long, val ten: Long = 0, val base: Long = 0)

@Serializable
data class Ten(val mark: Long, val day: Long)

/**
 * Ein Spielstand, wie er im Regal steht. Der Text dazu liegt für sich, siehe [SpielbuchStore.text].
 * @param id einmalig, auch wenn derselbe Stand zurückgeholt und wieder weggelegt wird
 * @param vv je Gerät ([SpielbuchStore.me]), wie weit es daran gebaut hat. Enthält ein Stand den anderen, ersetzt er ihn; sonst wurde getrennt gebaut.
 * @param by Name des Geräts, auf dem er entstand, etwa „Fernseher (Google TV)“
 * @param form Fassung des Spiels, das ihn schrieb. Eine unbekannte wird aufgehoben und weitergegeben, aber nie geöffnet.
 * @param line was darin steckt. Schreibt das Gerät, das den Stand gemacht hat: Nicht jedes kennt jedes Spiel.
 */
@Serializable
data class Head(val id: String, val vv: Map<String, Long>, val sha: String, val at: Long, val by: String, val form: Int, val line: String)

/** @param heads mehr als einer: getrennt gebaut, die Eltern wählen  @param aside aufgehoben  @param dropped endgültig gelöscht, mit Zeitpunkt */
@Serializable
data class Shelf(val heads: List<Head> = emptyList(), val aside: List<Head> = emptyList(), val dropped: Map<String, Long> = emptyMap())

/** Nur für Erwachsene. @param searches zuletzt Gesuchtes mit Zeitpunkt  @param cleared alles bis dahin ist vergessen */
@Serializable
data class Personal(val haptics: Timed<Boolean>? = null, val searches: Map<String, Long> = emptyMap(), val cleared: Long = 0)

/** Noch ohne Regeln: Bis der Abgleich steht, bleibt das eigene Buch, wie es ist. Aufgerufen wird es noch nirgends. */
@Suppress("UNUSED_PARAMETER")
fun merge(a: Spielbuch, b: Spielbuch): Spielbuch = a
