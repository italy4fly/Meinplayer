package app.meinplayer.ui

import androidx.annotation.DrawableRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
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
    data class Guide(val channelKey: String) : Screen
    data object Settings : Screen
    data class Categories(val type: ContentType) : Screen
    data object Family : Screen
    /** @param id null = neues Profil */
    data class EditProfile(val id: String?) : Screen
    /** @param fromChild aus dem Kinderprofil geöffnet; danach geht es dorthin zurück */
    data class Access(val id: String, val fromChild: Boolean = false) : Screen

    /** Nur für Erwachsene. */
    val parental get() = this is Settings || this is Categories || behindPin
    /** Nur mit Eltern-PIN. */
    val behindPin get() = this is Family || this is EditProfile || this is Access
}

/** Ein kleiner Stapel genügt: fünf Reiter, darüber Detailseiten. */
class NavViewModel : ViewModel() {
    var tab by mutableStateOf(Tab.HOME)
        private set
    val stack = mutableStateListOf<Screen>()

    var liveCategory by mutableStateOf<String?>(null)
    var movieCategory by mutableStateOf<String?>(null)
    var seriesCategory by mutableStateOf<String?>(null)
    var query by mutableStateOf("")

    /** Zuletzt berechnete Startseite, damit sie beim Zurückkehren sofort dasteht. */
    var picks by mutableStateOf<HomePicks?>(null)
    var heroIndex by mutableIntStateOf(0)
    /** Farbstimmung hinter der aktuellen Seite. */
    var glow by mutableStateOf<Ambience?>(null)

    /** Zählt je Reiter mit, wie oft seine Liste nach oben springen soll. */
    val jumps = mutableStateMapOf<Tab, Int>()

    /** Nochmal auf den offenen Reiter tippen führt wie gewohnt an den Anfang. */
    fun select(target: Tab) {
        if (tab == target && stack.isEmpty()) jump(target)
        stack.clear()
        tab = target
    }

    /** Von der Startseite über "Alle" in die volle Liste, immer von vorn. */
    fun browse(target: Tab) {
        jump(target)
        stack.clear()
        tab = target
    }

    private fun jump(target: Tab) { jumps[target] = (jumps[target] ?: 0) + 1 }

    fun open(screen: Screen) { if (stack.lastOrNull() != screen) stack.add(screen) }
    fun back() {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) else tab = Tab.HOME
    }

    /** Anderes Profil, frische App: nichts vom Vorgänger bleibt stehen. */
    fun reset(vararg screens: Screen) {
        stack.clear()
        stack.addAll(screens)
        tab = Tab.HOME
        liveCategory = null; movieCategory = null; seriesCategory = null
        query = ""
        picks = null
        heroIndex = 0
        glow = null
    }

    val canGoBack get() = stack.isNotEmpty() || tab != Tab.HOME
}
