package app.meinplayer.heldenkino

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.meinplayer.spiel.Baker

/** Die lebende Vorschau. Zwei Truppen wechseln sich ab: Während die eine spielt, zieht sich die andere hinter der Kulisse um. */
class Preview(private val u: Float, private val baker: Baker) {
    private val sides = Array(2) { Stage(Troupe(u)) }
    private var front = 0; private var busy = false
    private var wanted: Pair<Film, Panel>? = null
    /** Was gerade fertig dasteht. */
    var shown by mutableStateOf<Pair<Film, Panel>?>(null); private set
    val stage get() = sides[front]

    fun want(film: Film, p: Panel) { wanted = film to p; next() }
    private fun next() {
        val w = wanted ?: return; if (busy || w == shown) return
        busy = true; val back = 1 - front
        baker.bake({ if (w.second.deed == null) sides[back].backdrop(w.second) else sides[back].warm(w.first, w.second, PREVIEW_ACT) }) { front = back; busy = false; shown = w; next() }
    }
}
