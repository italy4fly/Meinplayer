package app.meinplayer.spielen

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import app.meinplayer.Graph
import app.meinplayer.data.SessionState
import app.meinplayer.data.guarded
import app.meinplayer.data.writeSafely
import app.meinplayer.sinceBoot
import app.meinplayer.spiel.Dial
import app.meinplayer.spiel.GameActivity
import app.meinplayer.spiel.Radio
import app.meinplayer.spiel.Tune
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread

/** Diese Sender gab es, bevor sich eine Auswahl merkte, welche sie schon kennt. */
private val FIRST = setOf("miniflux", "wolkenradio")

/** @param off Sender, die die Eltern ausgeschaltet haben. [last] ist der zuletzt gehörte, [known] sind alle, die es bei der letzten Änderung gab. */
@Serializable
data class RadioRule(val on: Boolean = true, val off: Set<String> = emptySet(), val last: String = "", val known: Set<String> = FIRST) {
    val stations get() = if (on) STATIONS.filter { it.id !in off } else emptyList()
    fun allow(s: Station, yes: Boolean) = copy(off = if (yes) off - s.id else off + s.id)
    /** Neue Sender sind von selbst dabei, ausser die Eltern haben schon einmal ausgewählt: Dann entscheiden sie auch über den neuen. */
    fun current(): RadioRule { val all = STATIONS.map { it.id }.toSet(); return copy(off = if (off.isEmpty()) off else off + (all - known), known = all) }
    /** Der Sender, mit dem es losgeht. */
    val first get() = stations.firstOrNull { it.id == last } ?: stations.firstOrNull()
}

fun RadioRule?.orDefault() = this ?: RadioRule()

/** Was die Eltern je Kind erlaubt haben, wie die Spielzeit nur auf diesem Gerät. */
class RadioRules(private val file: File, private val aside: (() -> Unit) -> Unit = { thread(name = "Kinderradio", isDaemon = true, block = it) }) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _kids = MutableStateFlow(try { json.decodeFromString<Map<String, RadioRule>>(file.readText()).mapValues { it.value.current() } } catch (_: IOException) { emptyMap() } catch (_: IllegalArgumentException) { emptyMap() })
    val kids: StateFlow<Map<String, RadioRule>> = _kids.asStateFlow()
    fun of(kid: String) = _kids.value[kid].orDefault()
    fun change(kid: String, by: (RadioRule) -> RadioRule) = keep(_kids.value + (kid to by(of(kid).current())))
    /** Das Profil gibt es nicht mehr. */
    fun forget(kid: String) = keep(_kids.value - kid)
    fun rename(ids: Map<String, String>) = keep(_kids.value.mapKeys { ids[it.key] ?: it.key })
    private fun keep(next: Map<String, RadioRule>) { if (next != _kids.value) { _kids.value = next; aside(::write) } }
    @Synchronized private fun write() { try { file.parentFile?.mkdirs(); file.writeSafely(json.encodeToString(_kids.value).toByteArray()) } catch (_: IOException) { } }
}

/** Das Kinderradio in MeinPlayer: Hier steht, wer es hören darf und was es beendet. */
class KidsRadio(context: Context, private val graph: Graph, private val room: GameRoom, folder: File) : Radio {
    val rules = RadioRules(File(folder, "radio.json"))
    private val set: RadioSet = RadioSet(receiver(context, graph) { onSign(it) }, STATIONS.first(), ::sinceBoot)
    val stand get() = set.stand
    override val tune: StateFlow<Tune> = set.stand.map { it.tune }.stateIn(graph.scope, SharingStarted.Eagerly, Tune.OFF)
    override val dial: StateFlow<Dial?> = combine(rules.kids, set.stand, graph.user.family) { _, _, _ -> around(graph.user.active.id)?.let { (now, next) -> Dial(next.name) { stationPicture(now, false) } } }.stateIn(graph.scope, SharingStarted.Eagerly, null)

    /** Weckt die Schleife unten. Sie ruht, solange nichts zu blenden und auf nichts zu warten ist. */
    private val bell = Channel<Unit>(Channel.CONFLATED)
    private fun poke() { bell.trySend(Unit) }
    private fun onSign(s: Sign) { set.sign(s); poke() }
    private val seen = HashSet<Activity>()
    /** Für wen es läuft: Wechselt das Profil, ist Schluss, auch von Kind zu Kind. */
    private var listener: String? = null

    init {
        graph.scope.launch { while (true) { var wait: Long? = null; guarded { wait = set.step() }; wait?.let { withTimeoutOrNull(it) { bell.receive() } } ?: if (wait == null) bell.receive() else Unit } }
        fun Flow<*>.watch() = onEach { guarded { check() } }.launchIn(graph.scope)
        // Ein Film, ein Sender, auch am Fernseher: Zwei Töne durcheinander verwirren. Danach bleibt das Radio aus.
        graph.player.state.map { it.item?.key }.distinctUntilChanged().onEach { if (it != null) off() }.launchIn(graph.scope)
        // Solange gespielt wird, ist jemand da, auch wenn das Radio selbst lange niemand berührt.
        room.time.book.onEach { set.touched() }.watch()
        graph.user.family.watch(); graph.repository.session.watch(); rules.kids.watch()
        (context.applicationContext as Application).registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) { seen += a; set.touched(); set.away(false); check() }
            // Baut Android die Seite nur neu auf, etwa für grössere Schrift, ist niemand weggegangen.
            override fun onActivityStopped(a: Activity) { seen -= a; if (seen.isEmpty() && !a.isChangingConfigurations) set.away(true); check() }
            override fun onActivityCreated(a: Activity, state: Bundle?) = Unit
            override fun onActivityResumed(a: Activity) = Unit
            override fun onActivityPaused(a: Activity) = Unit
            override fun onActivitySaveInstanceState(a: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(a: Activity) = Unit
        })
    }

    private fun kid() = graph.user.active.takeIf { it.child && room.shows(it.id) && graph.repository.session.value != SessionState.LoggedOut }?.id

    /** Für heute ist genug gespielt. In einem offenen Spiel gilt das erst, wenn es auch dort Abend wird. */
    fun asleep(kid: String) = room.time.of(kid).let { it.left == 0L || it.over && seen.none { a -> a is GameActivity<*, *, *> } }

    private fun off(ms: Long = RadioSet.OUT) { set.off(ms); poke() }

    private fun check() {
        val kid = kid()
        if (kid == null || kid != listener || set.stand.value.station !in rules.of(kid).stations) off() else if (asleep(kid)) off(RadioSet.NIGHT) else poke()
    }

    fun tap(station: Station) {
        val kid = kid() ?: return
        if (asleep(kid) || station !in rules.of(kid).stations) return
        // Klein in der Ecke läuft vielleicht noch ein Film. Er endet wie vor einem Spiel, seine Stelle ist gemerkt.
        if (graph.player.state.value.let { it.item != null && !it.casting }) graph.player.stop()
        listener = kid; rules.change(kid) { it.copy(last = station.id) }
        set.tap(station); poke()
    }

    override fun toggle() { val s = set.stand.value; val kid = kid() ?: return; (if (s.tune == Tune.OFF) rules.of(kid).first else s.station)?.let(::tap) }
    override fun turn() { kid()?.let(::around)?.let { (_, next) -> tap(next) } }
    /** Der Sender, der dran ist, und der danach. null, wenn höchstens einer erlaubt ist. */
    private fun around(kid: String): Pair<Station, Station>? {
        val rule = rules.of(kid); val all = rule.stations; val s = set.stand.value; if (all.size < 2) return null
        val now = if (s.tune == Tune.OFF || s.station !in all) rule.first!! else s.station
        return now to all[(all.indexOf(now) + 1) % all.size]
    }
    override fun beside(talk: Boolean, music: Boolean) { set.beside(talk, music); poke() }

    companion object {
        /** Nur Tests tauschen das aus. */
        internal var receiver: (Context, Graph, (Sign) -> Unit) -> Receiver = { context, graph, sign -> ExoReceiver(context.applicationContext, graph.http, sign) }
    }
}
