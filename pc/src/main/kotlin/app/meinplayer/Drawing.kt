package app.meinplayer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import javax.swing.SwingUtilities

/**
 * Kommt die Grafikkarte nicht mehr mit, braucht es ein neues Fenster: Wo Direct3D einmal gezeichnet hat, bleibt unter Windows alles andere unsichtbar.
 * Die Wiedergabe läuft dabei weiter.
 */
object Drawing {
    /** Zählt die Fenster. */
    var window by mutableIntStateOf(0); private set

    fun failed() = SwingUtilities.invokeLater {
        // Einmal noch mit der Grafikkarte, danach ohne.
        if (window > 0) System.setProperty("skiko.renderApi", "SOFTWARE")
        Log.write("Neues Fenster, ${if (window > 0) "ohne Grafikkarte" else "nochmals mit Grafikkarte"}")
        window++
    }
}
