package app.meinplayer.ui

import androidx.annotation.DrawableRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.meinplayer.Graph
import app.meinplayer.R
import app.meinplayer.core.ContentType
import app.meinplayer.data.HomePicks

enum class Tab(val label: String, @param:DrawableRes val icon: Int) {
    HOME("Start", R.drawable.ic_home),
    LIVE("Live-TV", R.drawable.ic_live),
    MOVIES("Filme", R.drawable.ic_movie),
    SERIES("Serien", R.drawable.ic_series),
    SEARCH("Suche", R.drawable.ic_search),
}

sealed interface Screen {
    data class MovieDetail(val id: Int) : Screen
    data class SeriesDetail(val id: Int) : Screen
    /** @param at Beginn der Sendung, um die es geht; null = was gerade läuft */
    data class Guide(val channelKey: String, val at: Long? = null) : Screen
    /** Woran das Handy erinnern soll. */
    data object Reminders : Screen
    data object Settings : Screen
    data class Categories(val type: ContentType) : Screen
    data object Family : Screen
    /** Profile mit den anderen Geräten abgleichen. */
    data object Devices : Screen
    /** Zugänge beim Anbieter verwalten. */
    data object Logins : Screen
    data object AddLogin : Screen
    /** @param id null = neues Profil */
    data class EditProfile(val id: String?) : Screen
    /** @param fromChild aus dem Kinderprofil geöffnet; danach geht es dorthin zurück */
    data class Access(val id: String, val fromChild: Boolean = false) : Screen

    /** Zeigt einen Titel oder einen Sender. */
    val title get() = this is MovieDetail || this is SeriesDetail || this is Guide
    /** Nur für Erwachsene. */
    val parental get() = this is Settings || this is Devices || this is Categories || behindPin
    /** Nur mit Eltern-PIN. */
    val behindPin get() = this is Family || this is EditProfile || this is Access || this is Logins || this is AddLogin
}

/** Ein kleiner Stapel genügt: fünf Reiter, darüber Detailseiten. */
class NavViewModel : ViewModel() {
    var tab by mutableStateOf(Tab.HOME)
        private set
    val stack = mutableStateListOf<Screen>()

    var liveCategory by mutableStateOf<String?>(null)
    /** Live-TV zeigt das Programm von 20:15 statt das von jetzt. */
    var evening by mutableStateOf(false)
    var movieCategory by mutableStateOf<String?>(null)
    var seriesCategory by mutableStateOf<String?>(null)
    var query by mutableStateOf("")
    /** Was die Suche auf dem Fold zuletzt gefunden hat, damit sie beim Zurückkehren sofort dasteht. */
    var found: Any? = null

    /** Zuletzt berechnete Startseite, damit sie beim Zurückkehren sofort dasteht. */
    var picks by mutableStateOf<HomePicks?>(null)
    var heroIndex by mutableIntStateOf(0)
    /** Farbstimmung hinter der aktuellen Seite. */
    var glow by mutableStateOf<Ambience?>(null)

    /** Farbstimmung des offenen Titels, wenn daneben noch die Startseite mit ihrer eigenen steht. */
    var besideGlow by mutableStateOf<Ambience?>(null)
    /** Aufgeklappt steht der offene Titel neben der Liste. Der nächste ersetzt ihn dann, statt sich darüberzulegen. */
    var beside = false

    /** Zählt je Reiter mit, wie oft seine Liste nach oben springen soll. */
    val jumps = mutableStateMapOf<Tab, Int>()

    /** Nochmal auf den offenen Reiter tippen führt wie gewohnt an den Anfang. */
    fun select(target: Tab) {
        typed = ""
        origin = null
        if (tab == target && stack.isEmpty()) jump(target)
        stack.clear()
        tab = target
    }

    /** Von der Startseite über "Alle" in die volle Liste, immer von vorn. */
    fun browse(target: Tab) {
        if (target == Tab.LIVE) evening = false
        jump(target)
        stack.clear()
        tab = target
    }

    private fun jump(target: Tab) { jumps[target] = (jumps[target] ?: 0) + 1 }

    fun open(screen: Screen) {
        typed = ""
        if (beside && screen.title && stack.singleOrNull()?.title == true) stack[0] = screen
        else if (stack.lastOrNull() != screen) stack.add(screen)
    }
    fun back() {
        val from = origin
        when {
            stack.isNotEmpty() -> stack.removeAt(stack.lastIndex)
            from != null -> { origin = null; tab = from.first; stack.addAll(from.second) }
            else -> tab = Tab.HOME
        }
    }

    /** Fernbedienung: Woher der eben gestartete Titel kam. Zurück führt wieder dorthin. */
    private var origin by mutableStateOf<Pair<Tab, List<Screen>>?>(null)

    /** Nach dem Auswählen gleich die Tasten zeigen. */
    fun showRemote() {
        if (tab == Tab.HOME && stack.isEmpty()) return
        origin = tab to stack.toList()
        stack.clear()
        tab = Tab.HOME
    }

    /** Fragt vor dem Verlassen nach, ob etwas verloren gehen soll; true = die Seite kümmert sich. */
    var guard: (() -> Boolean)? = null

    /** Die aktuelle Seite verlassen. Wer aus dem Kinderprofil kam, landet wieder dort. */
    fun leave(graph: Graph) {
        val screen = stack.lastOrNull()
        if (screen is Screen.Access && screen.fromChild) { reset(); graph.switchProfile(screen.id) } else back()
    }

    /** Halb getippte Sendernummer. Jede andere Taste verwirft sie. */
    var typed by mutableStateOf("")

    /** Zählt, wie oft es zurück zu den Tasten ging; offene Fenster schließen sich dabei. */
    var homes by mutableIntStateOf(0)
        private set

    fun home(graph: Graph) {
        homes++
        evening = false
        if (stack.lastOrNull() is Screen.Access) leave(graph)
        select(Tab.HOME)
    }

    /** Anderes Profil, frische App: nichts vom Vorgänger bleibt stehen. */
    fun reset(vararg screens: Screen) {
        origin = null
        typed = ""
        stack.clear()
        stack.addAll(screens)
        tab = Tab.HOME
        evening = false
        liveCategory = null; movieCategory = null; seriesCategory = null
        query = ""
        found = null
        picks = null
        heroIndex = 0
        glow = null
        besideGlow = null
    }

    val canGoBack get() = stack.isNotEmpty() || origin != null || tab != Tab.HOME
}
