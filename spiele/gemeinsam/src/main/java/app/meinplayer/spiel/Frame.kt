package app.meinplayer.spiel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Die fünf Tasten, die jede Fernbedienung hat. */
enum class Key { LEFT, RIGHT, UP, DOWN, OK }

/** Wie es um die Spielzeit steht. */
enum class Time { ENOUGH, SOON, OVER }
/** Das Spiel meldet, was gespielt wurde, und erfährt nie eine Zahl: In keinem Spiel gibt es eine Uhr. */
fun interface Allowance {
    fun spend(ms: Long): Time
    /** Die Ansage passt gerade nicht, etwa weil ein Menü davorliegt. Bei true meldet sich [Time.SOON] von selbst wieder, sonst merkt sie sich das Spiel. */
    fun later(): Boolean = false
}

/** Wo der Spielstand liegt und wie es um die Spielzeit steht. Ohne Spielzeit darf man, so lange man will. [radio] ist null, wo es keines gibt. */
class Home(val file: String, val prefs: String, val allowance: Allowance? = null, val radio: Radio? = null, val over: () -> Boolean = { false })

/** Was der Rahmen von jedem Spiel wissen muss. */
interface Playing {
    /** Das Kind hat sich verabschiedet, die Seite geht zu. */
    val closed: Boolean
    /** Wo im Spiel das Kind gerade ist. Damit geht es nach einem Neustart durch das System dort weiter. */
    val place: String
    /** Noch bei der Begrüssung: Nur hier darf ein Hinweis für die Eltern stehen. */
    val greeting: Boolean
    /** Auf dieser Seite ist unten links Platz für das Radio, siehe [RadioCorner]. Nur hier steht es. */
    val quiet: Boolean get() = greeting
    /** Dort ist nur eine schmale Spalte frei. */
    val slim: Boolean get() = false
    /** In dieser Richtung kommt kein Knopf des Spiels mehr: Nach unten geht es dann zum Radio. */
    fun edge(k: Key): Boolean = true
    /** Der letzte Abend von heute hat begonnen oder ist schon vorbei. */
    val ending: Boolean
    fun key(k: Key)
    /** Die Taste wurde eben neu gedrückt. Solange sie gehalten wird, kommt danach nur noch [key]. */
    fun pressed(k: Key) = key(k)
    fun back()
    /** Zurück, während der Rahmen auf dem Radio steht. */
    fun backFromRadio() = back()
    fun greet()
    /** Es gibt wieder Spielzeit. */
    fun morning()
    /** Das leise Geräusch im Hintergrund, falls es gerade eines geben soll. */
    fun loop()
    /** Die Seite ist gerade nicht mehr vorn: eine andere App, ein Anruf, der Bildschirm geht aus. */
    fun hidden() = Unit
}

/** So lange nach der letzten Berührung gilt noch als gespielt. */
const val IDLE = 60 * 90

/** Was die Spielzeit gerade verlangt: ansagen, dämmern lassen oder schlafen gehen. */
enum class Turn { NONE, SOON, DUSK, NIGHT }

/**
 * Der Feierabend, in jedem Spiel gleich: einmal ansagen, langsam dunkel werden, und schlafen gehen erst, wenn das Kind gerade nichts tut.
 * @param fade so viele Schritte dauert es, bis es dunkel ist
 */
class Evening(private val allowance: Allowance?, over: Boolean, private val fade: Int) {
    /** Für heute ist genug gespielt. */
    var over by mutableStateOf(over); private set
    /** Was gerade zu lesen und zu sehen ist, für alle, die nichts hören. */
    var words by mutableStateOf<String?>(null); private set
    private var wordsLeft = 0
    private var herald = false
    /** Schritte seit dem Beginn des letzten Abends; davor -1. */
    private var dusk = -1
    /** Dasselbe für das Bild: Es soll sich nur einmal ändern und nicht bei jedem Schritt. */
    private var dim by mutableStateOf(false)
    private var idle = 0
    private var spent = 0
    val ending get() = over || dim
    /** Es ist schon ganz dunkel: Neues fängt heute nicht mehr an. */
    val late get() = dusk > fade

    fun touch() { idle = 0 }
    /** Der Satz ist angekommen und gibt den Platz wieder frei. Kurz bleibt er immer stehen, sonst sähe ihn niemand. */
    fun heard() { if (!over && words != null && wordsLeft < 60 * 14) words = null }

    /**
     * Ein Schritt von einer Sechzigstelsekunde.
     * @param open es wird gespielt, die Zeit zählt
     * @param free nichts verdeckt den Satz, der jetzt stehen dürfte
     * @param held ein Finger liegt auf dem Bild
     * @param busy etwas ist mitten in der Bewegung
     */
    fun step(open: Boolean, free: Boolean, held: Boolean, busy: Boolean, soon: String): Turn {
        if (allowance == null) return Turn.NONE
        var turn = Turn.NONE
        idle++
        if (free && words != null && --wordsLeft <= 0) words = null
        if (!open) return turn
        // Liegt das Gerät nur offen da, spielt niemand.
        if (dusk < 0 && idle < IDLE && ++spent >= 60) { spent = 0; when (allowance.spend(1000)) { Time.ENOUGH -> Unit; Time.SOON -> herald = free || !allowance.later(); Time.OVER -> { dusk = 0; dim = true; turn = Turn.DUSK } } }
        if (herald && free && dusk < 0) { herald = false; words = soon; wordsLeft = 60 * 16; turn = Turn.SOON }
        if (dusk >= 0 && ++dusk > fade && settled(held, busy)) turn = Turn.NIGHT
        return turn
    }

    /** Niemand wird mitten in etwas unterbrochen. Nur wer ewig weitertippt oder den Finger liegen lässt, hält den Abend nicht auf. */
    private fun settled(held: Boolean, busy: Boolean) = if (held) idle > 60 * 20 else !busy && idle > 60 * 4 || dusk > fade + 60 * 45

    /** Schlafen gehen. Geschah es wegen der Spielzeit, gilt es für heute und [text] steht da. */
    fun night(text: String) { over = ending; words = text.takeIf { over } }
    fun asleep(text: String) { words = text }

    /** Ein neuer Tag, oder die Eltern haben noch etwas Zeit gegeben. */
    fun morning() { dusk = -1; dim = false; over = false; words = null; herald = false }
}

/** Ein Platz auf dem Bildschirm, in dp. */
data class Rect4(val x: Float, val y: Float, val w: Float, val h: Float) { val right get() = x + w; val bottom get() = y + h }

/** Ein Platz, auf dem der Rahmen der Fernbedienung stehen kann. [x] und [y] sagen nur, was neben und über einander liegt. */
class Spot<T>(val id: T, val x: Float, val y: Float)

/** Wohin eine Pfeiltaste führt: zum nächsten Platz in dieser Richtung. Gibt es dort keinen, bleibt der Rahmen stehen und geht nie verloren. */
fun <T> List<Spot<T>>.next(from: T, key: Key): T {
    val at = firstOrNull { it.id == from } ?: return firstOrNull()?.id ?: from
    var best = at; var least = Float.MAX_VALUE
    for (s in this) {
        val dx = s.x - at.x; val dy = s.y - at.y
        val along = when (key) { Key.LEFT -> -dx; Key.RIGHT -> dx; Key.UP -> -dy; Key.DOWN -> dy; Key.OK -> return from }
        val aside = kotlin.math.abs(if (key == Key.LEFT || key == Key.RIGHT) dy else dx)
        if (along <= .01f) continue
        val far = along + aside * if (key == Key.LEFT || key == Key.RIGHT) 3f else 1.2f
        if (far < least) { least = far; best = s }
    }
    return best.id
}
