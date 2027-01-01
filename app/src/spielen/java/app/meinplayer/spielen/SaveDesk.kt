package app.meinplayer.spielen

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Ein Spielstand, wie ihn die Eltern sehen. @param device wo er entstand, etwa „Fernseher (Google TV)“  @param at zuletzt gebaut, Millisekunden  @param line was darin steckt
 * @param vv wie weit daran gebaut ist, siehe [app.meinplayer.data.Head.vv]: Wird er inzwischen weitergebaut, ist er daran noch zu erkennen
 * @param tooNew aus einer neueren Fassung des Spiels: Auf diesem Gerät geht er erst nach dem Update auf
 */
data class SaveCard(val id: String, val device: String, val at: Long, val line: String, val tooNew: Boolean = false, val vv: Map<String, Long> = emptyMap())
/** Die Spielstände eines Kindes in einem Spiel, der jüngste zuerst. @param kid Kennung des Profils  @param game [Game.id] */
data class Choice(val kid: String, val game: String, val cards: List<SaveCard>)

/** @param tooNew sonst ist er zu gross */
data class Stuck(val kid: String, val game: String, val tooNew: Boolean)
private val NOTHING_STUCK = MutableStateFlow(emptyList<Stuck>())

/** Was die Eltern über die Spielstände aller Geräte wissen und entscheiden. Bedient wird sie nur hinter der PIN und auf dem Hauptfaden. */
interface SaveDesk {
    /** Getrennt gebaut, noch nicht entschieden. Bis dahin spielt jedes Gerät mit seinem eigenen Stand weiter. */
    val open: StateFlow<List<Choice>>
    /** Aufgehoben, siehe [choose]. */
    val kept: StateFlow<List<Choice>>
    /** Namen der Geräte, die noch für sich zählen, weil dort eine Version vor 4.8 läuft. Der PC gehört nie dazu. */
    val lagging: StateFlow<List<String>>
    /** Was die Eltern sonst noch wissen sollten: Dieser Stand kann gerade nicht mitgehen. */
    val stuck: StateFlow<List<Stuck>> get() = NOTHING_STUCK
    /** Ist das Spiel auf diesem Gerät noch offen? Dann wird es bei einer Wahl gespeichert und geschlossen. */
    fun busy(game: String) = false
    /** Mit diesem geht es weiter, die anderen werden aufgehoben. @return false: Inzwischen ist es anders, und nichts wurde entschieden */
    suspend fun choose(kid: String, game: String, card: SaveCard): Boolean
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
    override suspend fun choose(kid: String, game: String, card: SaveCard) = false
    override fun fetchBack(kid: String, game: String, id: String) = Unit
    override fun drop(kid: String, game: String, id: String) = Unit
}
