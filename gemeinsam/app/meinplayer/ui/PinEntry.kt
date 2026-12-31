package app.meinplayer.ui

import app.meinplayer.appGraph
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import app.meinplayer.Graph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class PinStep { ENTER, PASSWORD, CREATE, REPEAT }

/**
 * Der Ablauf hinter der PIN-Eingabe: abfragen, vergessen, neu festlegen. Wie sie aussieht, entscheidet jede App selbst.
 * @param change gleich eine neue festlegen – nur, wo die alte eben geprüft wurde
 */
internal class PinEntry(change: Boolean, private val graph: Graph, private val scope: CoroutineScope, private val onDone: () -> Unit, private val onWrong: () -> Unit) {
    // Kinderprofil ohne PIN gibt es nur nach einem Datenschaden: Dann hilft allein das TV-Passwort.
    var step by mutableStateOf(if (change) PinStep.CREATE else if (graph.pin.exists) PinStep.ENTER else if (graph.user.active.child) PinStep.PASSWORD else PinStep.CREATE)
        private set
    var digits by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    var wait by mutableLongStateOf(graph.pin.waitMs)
    private var first = ""
    private var error by mutableStateOf<String?>(null)

    val enabled get() = !busy && (wait == 0L || step != PinStep.ENTER)
    val alarm get() = error != null || wait > 0
    val hint get() = when {
        wait > 0 && (step == PinStep.ENTER || step == PinStep.PASSWORD) -> "Bitte warte noch ${(wait + 999) / 1000} Sekunden."
        error != null -> error!!
        step == PinStep.PASSWORD -> "Gib das Passwort deines TV-Zugangs ein. Danach legst du eine neue PIN fest."
        step == PinStep.CREATE -> "Damit bleiben Kinder in ihrem Bereich."
        step == PinStep.REPEAT -> "Zur Sicherheit noch einmal dieselben vier Ziffern."
        else -> "Vier Ziffern"
    }

    /** Zum Vorlesen: Die Wartezeit zählt dort in Schritten von zehn Sekunden, sonst käme jede Sekunde eine neue Ansage. */
    val spoken get() = if (wait > 0 && (step == PinStep.ENTER || step == PinStep.PASSWORD)) "Bitte warte noch etwa ${(wait + 9_999) / 10_000 * 10} Sekunden." else hint

    fun heading(title: String) = when (step) { PinStep.ENTER -> title; PinStep.PASSWORD -> "PIN vergessen?"; PinStep.CREATE -> "Eltern-PIN festlegen"; PinStep.REPEAT -> "PIN wiederholen" }

    private fun wrong(text: String) {
        error = text
        digits = ""
        wait = graph.pin.waitMs
        onWrong()
    }

    private fun complete(pin: String) {
        when (step) {
            PinStep.ENTER -> { busy = true; scope.launch { val right = graph.pin.check(pin); busy = false; if (right) onDone() else wrong("Das war nicht die richtige PIN.") } }
            PinStep.CREATE -> { first = pin; digits = ""; error = null; step = PinStep.REPEAT }
            PinStep.REPEAT -> if (pin == first) { busy = true; scope.launch { graph.pin.set(pin); busy = false; onDone() } } else { step = PinStep.CREATE; wrong("Die PINs sind verschieden. Nochmal bitte.") }
            PinStep.PASSWORD -> Unit
        }
    }

    fun press(d: Char) {
        if (!enabled || digits.length >= 4) return
        error = null
        digits += d
        if (digits.length == 4) complete(digits)
    }

    fun erase() { digits = digits.dropLast(1) }
    fun forgotten() { error = null; digits = ""; step = PinStep.PASSWORD }

    fun password(text: String) {
        if (busy || wait > 0 || text.isBlank()) return
        busy = true
        scope.launch {
            val right = graph.pin.attempt { graph.repository.isPassword(text) }
            busy = false
            if (right) { error = null; digits = ""; step = PinStep.CREATE } else wrong("Das ist nicht das Passwort deines TV-Zugangs.")
        }
    }
}

@Composable
internal fun rememberPinEntry(onDone: () -> Unit, change: Boolean = false, onWrong: () -> Unit): PinEntry {
    val graph = appGraph()
    val scope = rememberCoroutineScope()
    val done by rememberUpdatedState(onDone)
    val wrong by rememberUpdatedState(onWrong)
    val entry = remember { PinEntry(change, graph, scope, { done() }) { wrong() } }
    LaunchedEffect(Unit) { while (true) { entry.wait = graph.pin.waitMs; delay(500) } }
    return entry
}
