package app.meinplayer

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * „Spielen“ in den Kinderprofilen. Hier steht nur die Tür: Was dahinter liegt, steht in src/spielen und kommt nur in die Apps, die es mitgebaut bekommen.
 * So bleibt die Fernbedienung frei davon, und solange der Schalter aus ist, auch jede ausgelieferte App.
 */
interface Playroom {
    @get:DrawableRes val icon: Int
    /** Haben die Eltern das Spielen in diesem Kinderprofil nicht ausgeschaltet? */
    fun shows(kid: String): Boolean
    /** Für Kinder: die Seite mit den Spielen. */
    @Composable fun Page()
    /** Für Eltern: die Spielzeit, als Abschnitt in den Einstellungen. */
    @Composable fun Settings()

    companion object {
        const val LABEL = "Spielen"
        /** Nur Tests schalten das um. */
        internal var on = BuildConfig.GAMES
        internal fun of(context: Context, graph: Graph): Playroom? =
            if (on && !BuildConfig.REMOTE) Class.forName("app.meinplayer.spielen.GameRoom").getConstructor(Context::class.java, Graph::class.java).newInstance(context.applicationContext, graph) as Playroom else null
    }
}

/** Beendet das System die App, während ein Spiel offen ist, steht das Kind danach trotzdem wieder dort, wo es losging. */
@Composable
internal fun StayAtPlay(playing: Boolean, open: () -> Unit) {
    var was by rememberSaveable { mutableStateOf(false) }
    remember { if (was && !playing) open(); true }
    SideEffect { was = playing }
}
