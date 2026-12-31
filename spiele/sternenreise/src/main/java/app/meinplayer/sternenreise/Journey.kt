package app.meinplayer.sternenreise

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.meinplayer.spiel.Allowance
import app.meinplayer.spiel.Evening
import app.meinplayer.spiel.Key
import app.meinplayer.spiel.Playing
import app.meinplayer.spiel.Turn

const val SOON_WORDS = "Bald ist Feierabend auf der Sternenreise. Magst du noch eine Aufgabe machen?"
const val NIGHT_WORDS = "Jetzt landet die Rakete. Deine Sterne sind gut aufgehoben. Gute Nacht."
const val ASLEEP_WORDS = "Die Rakete schläft schon. Morgen geht es weiter. Gute Nacht."
/** So lange dauert es, bis es dunkel ist: Zeit genug, um die Aufgabe in Ruhe fertig zu machen. */
const val FADE = 60 * 40

/** Warum statt der Seite ein Hinweis dasteht: Das Gerät hat keine Anzeige für Seiten, oder sie ist zu alt oder gerade ausgefallen. */
enum class Trouble { MISSING, OLD, FAILED }

/** Was die Sternenreise vom Gerät braucht. [run] führt eine Zeile in der Seite aus. */
interface Stage { fun run(script: String); fun say(text: String, after: Boolean = false); val speaking: Boolean }

/**
 * Der Rahmen um die Seite, ohne Bild und Ton: wo das Kind gerade ist, Spielzeit, Abend und der Weg hinaus.
 * @param round die Runde, die vor einem Neustart durch das System lief, so wie die Seite sie gemeldet hat; sonst leer
 */
class Journey(private val stage: Stage, allowance: Allowance?, over: Boolean, round: String = "", private val clock: () -> Long) : Playing {
    /** Die laufende Runde. Was darin steht, versteht nur die Seite. */
    var round = round; private set
    /** Wo in der Seite das Kind ist, mit ihren eigenen Namen; „aufgabe“ heisst, dass eine offen ist. */
    var where by mutableStateOf("home"); private set
    var trouble by mutableStateOf<Trouble?>(null); private set
    /** Die Eltern-PIN wird gerade eingegeben. */
    var asking by mutableStateOf(false); private set
    var night by mutableStateOf(over); private set
    override var closed by mutableStateOf(false); private set
    override var greeting by mutableStateOf(round.isEmpty()); private set
    /** Auch in der Runde: Der Weg zur Startseite kostete sonst ihre Sterne. */
    override val quiet get() = where in RADIO && !night && trouble == null && !asking
    /** Die Webansicht ist breiter als hoch: genau das, woran sich auch die Seite entscheidet. Der ganze Bildschirm kann neben einer Kamera anders sein. */
    var broad by mutableStateOf(false)
    /** Quer steht das Radio neben der Aufgabe in einer eigenen Spalte. */
    override val slim get() = broad && where != "home"
    /** 0 hell, 1 Abend. */
    var dark by mutableStateOf(0f); private set
    private val evening = Evening(allowance, over, FADE).also { if (over) it.asleep(ASLEEP_WORDS) }
    private var nightFrom = clock()
    val over get() = evening.over
    val words get() = evening.words
    override val ending get() = evening.ending
    override val place get() = round

    /** Darf noch eine Aufgabe oder Runde anfangen? Danach fragt die Seite von einem anderen Faden aus. */
    @Volatile var more = !over; private set

    /** Einmal je Sekunde, solange das Spiel zu sehen ist. */
    fun second() {
        val here = !night && trouble == null && !asking && where != "parents"
        if (ending && !night) dark = (dark + 60f / FADE).coerceAtMost(1f)
        // Ein Satz zählt als beschäftigt: Zum neuen Sticker soll noch alles gesagt sein.
        val busy = where == "aufgabe" || stage.speaking
        for (i in 1..60) when (evening.step(here, here, false, busy, SOON_WORDS)) {
            Turn.NONE, Turn.DUSK -> Unit
            // Erst nach dem Satz der Seite, sonst fehlte die Aufgabe.
            Turn.SOON -> stage.say(SOON_WORDS, after = true)
            Turn.NIGHT -> { sleep(); break }
        }
        more = !evening.late && !night
    }

    /** Die Seite meldet, wo das Kind ist. „abend“ heisst: Die Aufgabe ist fertig, und eine neue gibt es heute nicht mehr. */
    fun at(place: String, round: String = "") {
        unanswered = null; this.round = round.takeIf { it.length < 2000 }.orEmpty()
        if (place == "abend") { if (ending) sleep() } else { where = place; if (place != "home") greeting = false }
    }
    fun touch() { evening.touch(); greeting = false }
    fun heard() = evening.heard()

    private fun sleep() {
        if (night) return
        stage.run("window.__pause && window.__pause()")
        evening.night(NIGHT_WORDS); night = true; more = false; nightFrom = clock(); stage.say(words ?: NIGHT_WORDS)
    }
    /** Die Eltern haben noch etwas Zeit gegeben: Wer mag, weckt die Rakete und macht dort weiter, wo er war. */
    fun wake() { if (over) return; night = false; more = true; evening.touch(); stage.run(RESUME) }
    override fun morning() { evening.morning(); dark = 0f; more = !night }

    fun askParents() { if (!night) asking = true }
    fun parents(right: Boolean) { asking = false; if (right) stage.run("window.__parents && window.__parents()") }

    /** Ohne Anzeige gibt es nichts zu spielen. Das Spiel geht trotzdem auf und sagt freundlich, woran es liegt. */
    fun fails(why: Trouble) { trouble = why; restarts() }
    /** Die Seite ist weg. Ihre Runde bleibt gemerkt, sie bekommt sie beim nächsten Öffnen zurück. */
    fun restarts() { asking = false; where = "home"; unanswered = null }
    fun again() { trouble = null }

    /** Wer mehrmals schnell drückt, soll die Gutenacht noch sehen. */
    fun leave() { if (!night || clock() - nightFrom > 1500) closed = true }
    /** Seit wann die Seite auf „Zurück“ nichts gesagt hat. Hängt sie, muss man trotzdem hinauskommen. */
    private var unanswered: Long? = null
    /** Zurück führt zuerst auf die Startseite und erst von dort hinaus. */
    override fun back() {
        evening.touch()
        if (asking) asking = false
        else if (night || trouble != null || where == "home" || unanswered.let { it != null && clock() - it > 1500 }) leave()
        else { if (unanswered == null) unanswered = clock(); stage.run("window.__back && window.__back()") }
    }

    override fun greet() { if (night) stage.say(words ?: ASLEEP_WORDS) }
    override fun key(k: Key) = Unit
    override fun loop() = Unit
}
/** Diese Teile der Seite halten unten links Platz für das Radio, siehe „body.radio“ in index.html. */
private val RADIO = setOf("home", "intro", "game", "aufgabe", "done")
internal const val RESUME = "window.__resume && window.__resume()"
