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
import app.meinplayer.core.KidsAccess
import app.meinplayer.core.Title
import app.meinplayer.core.search.Sort
import app.meinplayer.data.HomePicks
import app.meinplayer.data.Library
import java.lang.ref.WeakReference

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
    /** Was von dieser Person bekannt ist. */
    data class Person(val name: String) : Screen
    /** Woran das Handy erinnern soll. */
    data object Reminders : Screen
    /** Was auch ohne Internet geht. */
    data object Downloads : Screen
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

    /** Zeigt einen Titel, einen Sender oder eine Person. */
    val title get() = this is MovieDetail || this is SeriesDetail || this is Guide || this is Person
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
    /** Was die Suche zuletzt gefunden hat, damit sie beim Zurückkehren sofort dasteht. */
    var found: Any? = null

    // Neue Suche: Was eingegrenzt ist, bleibt beim Drehen, Falten und Zurückkommen stehen.
    var wish by mutableStateOf(Selection())
    var movieWish by mutableStateOf(LIST)
    var seriesWish by mutableStateOf(LIST)
    /** Es wird gerade getippt: Dann helfen Vorschläge. */
    var suggesting by mutableStateOf(false)
    /** Zuletzt Gefundenes je Seite, damit sie beim Zurückkehren sofort dasteht. */
    val kept = HashMap<String, Any>()
    var themes by mutableStateOf<Themes?>(null)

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
        endVisit()
        typed = ""
        origin = null
        if (tab == target && stack.isEmpty()) jump(target)
        stack.clear()
        tab = target
    }

    /** Von der Startseite über "Alle" in die volle Liste, immer von vorn. */
    fun browse(target: Tab) {
        endVisit()
        if (target == Tab.LIVE) evening = false
        jump(target)
        stack.clear()
        tab = target
    }

    private fun jump(target: Tab) { jumps[target] = (jumps[target] ?: 0) + 1 }

    fun open(screen: Screen) {
        typed = ""
        if (screen is Screen.Access && screen !in stack) draft = null
        if (stack.lastOrNull() != screen) visits[screen] = visit(screen) + 1
        if (beside && screen.title && stack.isNotEmpty() && stack.all { it.title }) { stack.removeRange(1, stack.size); stack[0] = screen }
        else if (stack.lastOrNull() != screen) stack.add(screen)
    }

    private val visits = HashMap<Screen, Int>()
    /** Zum wievielten Mal jemand diese Seite neu öffnet. Neu geöffnet beginnt sie oben, nur der Weg zurück führt an die alte Stelle. */
    fun visit(screen: Screen) = visits[screen] ?: 0

    /** Von einem Titel zu einem ähnlichen. Zurück führt denselben Weg wieder zurück; wer im Kreis geht, landet auf der schon offenen Seite, und sehr lange Wege vergessen ihren Anfang. */
    fun follow(screen: Screen) {
        typed = ""
        if (stack.lastOrNull() != screen) visits[screen] = visit(screen) + 1
        val at = stack.indexOf(screen)
        if (at >= 0) { if (at < stack.lastIndex) stack.removeRange(at + 1, stack.size) }
        else { stack.add(screen); if (stack.size > TRAIL) stack.removeAt(if (stack.first() is Screen.Access) 1 else 0) }
    }

    // Nur lose gemerkt: Ein überholter Katalog soll nicht deswegen im Speicher bleiben.
    private var alikeIn = WeakReference<Library>(null)
    private val alike = LinkedHashMap<String, List<Title>>()
    /** „Mehr wie dieser“ der zuletzt offenen Titel, solange die Bibliothek dieselbe ist. */
    fun alike(library: Library, key: String): List<Title>? = alike[key].takeIf { alikeIn.get() === library }
    fun keep(library: Library, key: String, titles: List<Title>) {
        if (alikeIn.get() !== library) { alike.clear(); alikeIn = WeakReference(library) }
        alike[key] = titles
        if (alike.size > 2 * TRAIL) alike.remove(alike.keys.first())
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

    /** Noch nicht freigegebene Auswahl und für wen sie ist. Gehört zur offenen Seite, auch solange eine andere oder „Wer schaut?“ sie verdeckt. */
    var draft by mutableStateOf<Pair<String, KidsAccess>?>(null)

    /** Bringt aus dem Besuch der Eltern zurück zum Kind. */
    private var comeBack: (() -> Unit)? = null

    /** Eltern sind aus dem Kinderprofil heraus hier, auch wenn über den Freigaben inzwischen etwas anderes offen ist. */
    private val visit get() = (stack + origin?.second.orEmpty()).any { it is Screen.Access && it.fromChild }

    /** Wohin es auch geht: Ohne die Freigaben im Stapel gehört die App wieder dem Kind. @return false, wenn niemand zu Besuch ist */
    fun endVisit(): Boolean = visit.also { if (it) { reset(); comeBack?.invoke() } }

    /** „Für Eltern“ im leeren Kinderprofil, nach der PIN: Eltern geben etwas frei, danach gehört die App wieder dem Kind. */
    fun letParentsIn(graph: Graph) {
        val kid = graph.user.active.id
        val parent = graph.user.family.value.profiles.firstOrNull { !it.child } ?: return
        comeBack = { graph.switchProfile(kid) }
        reset(Screen.Access(kid, fromChild = true))
        graph.user.visiting()
        graph.switchProfile(parent.id)
    }

    /** Die Seite ist weg, die App lebt vielleicht noch weiter: Beim nächsten Öffnen stünde sonst das Profil der Eltern offen. */
    override fun onCleared() { endVisit() }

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
        draft = null
        wish = Selection(); movieWish = LIST; seriesWish = LIST
        suggesting = false
        kept.clear()
        themes = null
        picks = null
        heroIndex = 0
        glow = null
        besideGlow = null
        alike.clear(); alikeIn.clear()
    }

    /** So viele Titel weit merkt sich die App den Weg. */
    private companion object { const val TRAIL = 6; val LIST = Selection(sort = Sort.NEW) }

    val canGoBack get() = stack.isNotEmpty() || origin != null || tab != Tab.HOME
}
