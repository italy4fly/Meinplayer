package app.meinplayer.spielen

import app.meinplayer.ui.SYNC_STAYS
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Alle Texte rund um Spielstände und Spielzeit auf mehreren Geräten, für Handy, Fold und Fernseher gemeinsam.

// ---- Regeln ----

/** @param linked mit anderen Geräten verbunden  @param stays darunter eine Fernbedienung, die auch mit dunklem Bildschirm weitergibt */
internal fun rules(linked: Boolean, stays: Boolean = false) =
    (if (linked) "Gilt für alle Spiele zusammen und auf allen verbundenen Geräten zusammen. Abgeglichen wird, wenn MeinPlayer auf zwei Geräten im selben WLAN gleichzeitig offen ist. Bis dahin zählt jedes für sich." + (if (stays) " $SYNC_STAYS" else "") else "Gilt für alle Spiele zusammen und nur auf diesem Gerät.") +
        " Kurz vor Schluss sagt es das Spiel, dann wird es dort Abend. Um 4 Uhr früh beginnt ein neuer Tag."
internal fun radioRules(linked: Boolean, lagging: List<String> = emptyList()) = "Das Radio kommt aus dem Internet und braucht etwa 60 bis 90 MB in der Stunde, unterwegs von deinem Datenvolumen. Es zählt nicht zur Spielzeit. Ist sie um, bleibt auch das Radio bis zum nächsten Tag still. " +
    if (linked) "Diese Auswahl gilt auf allen verbundenen Geräten." + (if (lagging.isEmpty()) "" else " Auf ${names(lagging)} gilt sie erst mit Version 4.8.") else "Diese Auswahl gilt nur auf diesem Gerät."

internal const val HERE = "Spielen auf diesem Gerät"
internal const val HERE_TEXT = "Ausgeschaltet ist „Spielen“ hier nicht zu sehen, auf den anderen Geräten schon"
internal const val AWAY_TEXT = "Auf diesem Gerät ausgeschaltet"

/** Geräte, die noch eine ältere Version haben. */
internal fun lagging(devices: List<String>) = if (devices.isEmpty()) "" else "Auf ${names(devices)} wird die Spielzeit noch für sich gezählt. Spielstände, Spielzeit und Kinderradio gehen erst mit Version 4.8 mit."
private fun names(devices: List<String>) = devices.map { "„$it“" }.let { if (it.size == 1) it[0] else "${it.dropLast(1).joinToString()} und ${it.last()}" }

// ---- Einmal nach dem Update ----

internal fun nowTogether(kid: String, limit: Int) = "Neu gilt die Spielzeit für alle Geräte zusammen: " + (if (limit >= Allotment.ALL) "uneingeschränkt" else if (limit == 0) "aus" else "$limit Minuten am Tag") + " für $kid. Stimmt das so?"
internal const val FITS = "Passt"
internal const val CHANGE = "Ändern"
internal const val NOW_TOGETHER = "Gilt neu für alle Geräte zusammen. Stimmt das so?"

// ---- Getrennt gebaut ----

/** Alle Spiele, auch jene, die es auf diesem Gerät nicht gibt: Am Fernseher lässt sich auch über die Sternenreise entscheiden. */
internal val TITLES = linkedMapOf("klotzhafen" to "Klotzhafen", "heldenkino" to "Heldenkino", "inselretter" to "Inselretter", "wuerfelwelt" to "Würfelwelt", "sternenreise" to "Sternenreise")
private fun she(game: String) = game == "wuerfelwelt" || game == "sternenreise"
/** „Im Klotzhafen“, aber „In der Würfelwelt“; Inselretter sind mehrere, darum „Im Spiel Inselretter“. */
internal fun inside(game: String) = (if (she(game)) "in der " else if (game == "inselretter") "im Spiel " else "im ") + TITLES[game]
private fun count(n: Int) = when (n) { 2 -> "Zwei"; 3 -> "Drei"; 4 -> "Vier"; else -> "$n" }

internal fun openTitle(kid: String, n: Int) = "${count(n)} Spielstände von $kid"
internal fun openText(game: String, n: Int) = "${inside(game).replaceFirstChar(Char::uppercase)} wurde auf ${if (n == 2) "zwei" else "mehreren"} Geräten gespielt. ${if (n == 2) "Beide" else "Alle"} sind noch da."
internal const val WHICH = "Welcher Stand soll weitergehen?"
internal fun whichText(kid: String, game: String, n: Int) = "$kid hat ${inside(game)} auf mehreren Geräten gespielt, ohne dass sie sich dazwischen abgleichen konnten. Wählt am besten gemeinsam. " +
    if (n == 2) "Der andere Stand wird aufgehoben, ihr könnt ihn jederzeit zurückholen." else "Die anderen werden aufgehoben, ihr könnt sie jederzeit zurückholen."
internal fun from(device: String) = "Vom $device"
internal fun built(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val t = Instant.ofEpochMilli(at).atZone(zone); val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val day = when (t.toLocalDate()) { today -> "heute"; today.minusDays(1) -> "gestern"; else -> date(t.toLocalDate(), today) }
    return "Zuletzt gespielt: $day, ${CLOCK.format(t)} Uhr"
}
private fun date(d: LocalDate, today: LocalDate) = DateTimeFormatter.ofPattern(if (d.year == today.year) "d. MMMM" else "d. MMMM yyyy", Locale.GERMAN).format(d)
private val CLOCK = DateTimeFormatter.ofPattern("HH:mm")

internal const val GO_ON = "Mit diesem weiterspielen"
internal const val LATER = "Später entscheiden"
internal fun sure(device: String) = "Mit dem Stand vom $device weiterspielen?"
/** @param linked nach „Abgleich beenden“ steht eine offene Wahl noch da, andere Geräte geht sie aber nichts mehr an */
internal fun sureText(n: Int, linked: Boolean) = (if (linked) "Er gilt dann auf allen Geräten. " else "") + "${if (n == 2) "Der andere liegt" else "Die anderen liegen"} ${if (linked) "" else "dann "}unter „$KEPT“."
internal const val GO = "Weiterspielen"
internal const val CANCEL = "Abbrechen"
internal fun done(linked: Boolean) = if (linked) "Erledigt. Auf den anderen Geräten gilt es, sobald sie sich abgleichen." else "Erledigt."
internal const val AGAIN = "Inzwischen hat sich etwas geändert. Bitte wählt noch einmal."
internal const val READY = "Fertig"
internal const val STILL_OPEN = "Das Spiel ist noch offen. Es wird gespeichert und geschlossen."

// ---- Aufgehoben ----

internal const val KEPT = "Aufgehobene Spielstände"
internal const val KEPT_TEXT = "Nichts davon verschwindet von selbst."
internal const val NOTHING_KEPT = "Gerade liegt hier nichts."
internal fun keptLine(n: Int) = if (n == 1) "Ein Stand zum Zurückholen" else "$n Stände zum Zurückholen"
internal const val FETCH_BACK = "Zurückholen"
internal const val FETCH_BACK_TEXT = "Der jetzige Stand wird dafür aufgehoben."
internal const val DROP = "Löschen"
internal fun dropText(linked: Boolean) = "Diesen Stand endgültig löschen? Das ${if (linked) "gilt für alle Geräte und " else ""}lässt sich nicht rückgängig machen."

// ---- Wenn etwas nicht geht ----

internal fun tooNew(kid: String, game: String) = "Der Spielstand von $kid ${inside(game)} kommt aus einer neueren Version von MeinPlayer. Bis zum Update geht hier der eigene weiter."
internal const val TOO_NEW = "Dieser Stand kommt aus einer neueren Version von MeinPlayer. Um damit weiterzuspielen, braucht dieses Gerät das Update."
internal fun tooBig(kid: String, game: String) = "Der Spielstand von $kid ${inside(game)} ist zu gross geworden und bleibt nur auf diesem Gerät."

// ---- Fürs Kind ----

/** Steht auf der Seite „Spielen“, wenn die Zeit um ist, und führt über die PIN zu [TEN]. */
internal const val PARENTS = "Für Eltern"
internal const val SECOND = "Von diesem Spiel gibt es noch einen zweiten Stand. Du kannst einfach weiterspielen. Sag es deinen Eltern, dann sucht ihr zusammen aus, welcher weitergeht."
/** Am Fernseher ist unter der Karte kein Platz dafür: Dort steht unter allen Spielen eine einzige Zeile. */
internal fun second(games: List<String>) = (games.singleOrNull()?.let { (if (she(it)) "Von der " else if (it == "inselretter") "Vom Spiel " else "Vom ") + TITLES[it] } ?: "Von ${games.size} Spielen") + " gibt es noch einen zweiten Stand. Sag es deinen Eltern."
