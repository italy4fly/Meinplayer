package app.meinplayer.spielen

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Ein Spielstand, wie ihn die Eltern sehen. @param device wo er entstand, etwa „Fernseher (Google TV)“  @param at zuletzt gebaut, Millisekunden  @param line was darin steckt */
data class SaveCard(val id: String, val device: String, val at: Long, val line: String)
/** Die Spielstände eines Kindes in einem Spiel, der jüngste zuerst. @param kid Kennung des Profils  @param game [Game.id] */
data class Choice(val kid: String, val game: String, val cards: List<SaveCard>)

/** Was die Eltern über die Spielstände aller Geräte wissen und entscheiden. Bedient wird sie nur hinter der PIN und auf dem Hauptfaden. */
interface SaveDesk {
    /** Getrennt gebaut, noch nicht entschieden. Bis dahin spielt jedes Gerät mit seinem eigenen Stand weiter. */
    val open: StateFlow<List<Choice>>
    /** Aufgehoben, siehe [choose]. */
    val kept: StateFlow<List<Choice>>
    /** Namen der Geräte, die noch für sich zählen, weil dort eine Version vor 4.8 läuft. Der PC gehört nie dazu. */
    val lagging: StateFlow<List<String>>
    /** Mit diesem geht es weiter, die anderen werden aufgehoben. */
    fun choose(kid: String, game: String, id: String)
    /** Tauscht einen aufgehobenen Stand mit dem jetzigen. */
    fun fetchBack(kid: String, game: String, id: String)
    /** Löscht einen aufgehobenen Stand auf allen Geräten, endgültig. */
    fun drop(kid: String, game: String, id: String)
}

/** Solange nichts abgeglichen wird, gibt es auch nichts zu wählen. */
internal object EmptyDesk : SaveDesk {
    override val open = MutableStateFlow(emptyList<Choice>())
    override val kept = MutableStateFlow(emptyList<Choice>())
    override val lagging = MutableStateFlow(emptyList<String>())
    override fun choose(kid: String, game: String, id: String) = Unit
    override fun fetchBack(kid: String, game: String, id: String) = Unit
    override fun drop(kid: String, game: String, id: String) = Unit
}
