package app.meinplayer

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.meinplayer.core.Catalog
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Names
import app.meinplayer.core.Program
import app.meinplayer.data.Family
import app.meinplayer.data.SessionState
import app.meinplayer.data.guarded
import app.meinplayer.data.readPatiently
import app.meinplayer.data.writeSafely
import app.meinplayer.ui.clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.abs

/**
 * An diese Sendung soll das Handy erinnern.
 * @param id zufällig: Nur sie steht in der Benachrichtigung, damit niemand sonst etwas daraus lesen oder sich eine ausdenken kann
 * @param owner das Profil, dem sie gehört
 * @param told schon gemeldet; sie bleibt bis zum Ende der Sendung liegen, damit ein Tipp noch etwas findet
 */
@Serializable
data class Reminder(
    val id: String, val owner: String, val channel: String, val name: String, val title: String, val start: Long, val end: Long, val setAt: Long, val adult: Boolean = false, val told: Boolean = false,
) {
    /** Ab hier darf gemeldet werden. Wer kurz vor Beginn die Glocke antippt, soll nicht im selben Moment erinnert werden. */
    val from: Long get() = minOf(start, maxOf(start - Reminders.EARLY, setAt + 60))
    // Was jemand schauen will, gehört in kein Protokoll.
    override fun toString() = "Reminder(***)"
}

/** Wer gerade schaut und wer es sonst noch könnte: Klingelt es bei geschlossener App, muss das ohne die Profile zu beantworten sein. */
@Serializable
data class Person(val name: String, val child: Boolean)

/** Was nur dieses Gerät angeht: Es wird weder abgeglichen noch gesichert. @param searches zuletzt gesucht, je Profil. Seit 4.8 gleicht [PersonalSync] sie ab, hier steht dann, was zu zeigen ist. */
@Serializable
data class Notes(
    val active: String = "", val people: Map<String, Person> = emptyMap(), val reminders: List<Reminder> = emptyList(), val searches: Map<String, List<String>> = emptyMap(),
    /** Android wurde schon um Erlaubnis für Benachrichtigungen gebeten. */
    val asked: Boolean = false,
) {
    fun find(owner: String, channel: LiveChannel, p: Program) = reminders.firstOrNull { it.owner == owner && it.channel == channel.key && Reminders.same(it, p) }
    /** Was noch kommt, das Nächste zuerst. */
    fun coming(owner: String, now: Long) = reminders.filter { it.owner == owner && it.start > now }.sortedBy { it.start }
}

/**
 * Erinnert an Sendungen. Funktioniert auch, wenn die App nicht läuft: Dann weckt Android nur [ReminderReceiver].
 *
 * Zur Pünktlichkeit: Auf die Minute genaue Wecker verlangen eine Erlaubnis, die eine Fernseh-App nicht braucht. Ohne sie verspricht Android nur
 * ein Zeitfenster von zehn Minuten, und einem lange unberührten Handy nicht einmal das. Darum stellt die App zwei Wecker:
 * Einer hat sein Fenster von zwölf bis zwei Minuten vor Beginn. Android weckt darin meistens am Schluss, also zwei Minuten vorher, manchmal früher, aber nie zu spät.
 * Der andere kommt auch im Tiefschlaf durch, darf sich dort aber bis zu einer Stunde verspäten: Er klingelt entsprechend früher und stellt sich dann, je näher
 * der Beginn rückt, immer genauer nach. Auch damit kann eine Meldung im Einzelfall zu spät kommen. In ihr steht deshalb immer, wann es beginnt oder seit wann es läuft.
 */
class Reminders(
    private val context: Context, private val scope: CoroutineScope, internal var now: () -> Long = { System.currentTimeMillis() / 1000 }, private val file: File = File(context.filesDir, "am-geraet.json"),
) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val fileLock = Any()
    private val alarmLock = Any()
    private val _notes = MutableStateFlow(read())
    val notes: StateFlow<Notes> = _notes.asStateFlow()

    /** Ist die App zu sehen? Dann meldet sie es selbst, statt sich eine Benachrichtigung zu schicken. */
    internal var visible: () -> Boolean = { false }
    private val _banner = MutableStateFlow<List<Reminder>>(emptyList())
    val banner: StateFlow<List<Reminder>> = _banner.asStateFlow()
    private val _wanted = MutableStateFlow<Reminder?>(null)
    /** Darauf hat jemand getippt. */
    val wanted: StateFlow<Reminder?> = _wanted.asStateFlow()

    // ---- Merken ----

    private fun read(): Notes = try { if (file.exists()) json.decodeFromString(file.readPatiently()) else Notes() } catch (_: Exception) { Notes() }

    /** Sofort sichern: Danach darf Android die App beenden. */
    internal fun save() = synchronized(fileLock) {
        try { file.writeSafely(json.encodeToString(_notes.value).toByteArray()) } catch (_: IOException) { /* Speicher voll: Bis zum nächsten Neustart gilt es trotzdem. */ }
    }

    private fun change(edit: (Notes) -> Notes) {
        val changed = synchronized(this) { val old = _notes.value; _notes.value = edit(old); old != _notes.value }
        if (changed) scope.launch { save() }
    }

    enum class Answer { ON, OFF, FULL }

    /** Die Glocke: an oder aus. */
    fun toggle(channel: LiveChannel, p: Program): Answer {
        val owner = _notes.value.active
        _notes.value.find(owner, channel, p)?.let { remove(it.id); return Answer.OFF }
        if (_notes.value.coming(owner, now()).size >= LIMIT) return Answer.FULL
        change { it.copy(reminders = it.reminders + Reminder("e" + UUID.randomUUID().toString().take(12), owner, channel.key, channel.name, p.title, p.start, p.end, now(), channel.adult)) }
        arm()
        return Answer.ON
    }

    fun remove(id: String) = drop { it.id == id }

    private fun drop(gone: (Reminder) -> Boolean) {
        val out = _notes.value.reminders.filter(gone)
        if (out.isEmpty()) return
        change { n -> n.copy(reminders = n.reminders - out.toSet()) }
        for (r in out) { withdraw(r); if (_wanted.value?.id == r.id) _wanted.value = null }
        arm()
    }

    private fun asked() = change { it.copy(asked = true) }

    /** Kinder hinterlassen keine Suchen, und finden darum auch keine. */
    fun searched(text: String) {
        val q = text.trim()
        val id = _notes.value.active
        if (q.length < 2 || _notes.value.people[id]?.child != false) return
        change { n -> n.copy(searches = n.searches + (id to (listOf(q) + n.searches[id].orEmpty().filterNot { PersonalSync.replaces(q, it) }).take(PersonalSync.MOST))) }
        personal?.searched(id, q)
    }
    fun forgetSearches() { val id = _notes.value.active; change { it.copy(searches = it.searches - id) }; personal?.forget(id) }
    private var personal: PersonalSync? = null

    // ---- Wecken ----

    /** Meldet, was fällig ist, räumt weg, was vorbei ist, und stellt die Wecker für das Nächste. */
    fun check() {
        val t = now()
        val due = synchronized(this) {
            val due = _notes.value.reminders.filter { !it.told && it.from <= t && it.end > t }
            val ids = due.mapTo(HashSet()) { it.id }
            change { n -> n.copy(reminders = n.reminders.mapNotNull { if (it.end <= t) null else if (it.id in ids) it.copy(told = true) else it }) }
            due
        }
        if (due.isNotEmpty()) if (visible()) _banner.update { it + due } else { due.forEach { post(it) }; unseen.update { it + due.map(Reminder::id) } }
        arm()
    }

    /** Glocke, Wecker und neues Programm können gleichzeitig kommen: Nacheinander gilt am Schluss immer der neueste Stand. */
    private fun arm(): Unit = synchronized(alarmLock) {
        if (BuildConfig.REMOTE) return@synchronized
        val alarms = context.getSystemService(AlarmManager::class.java)
        val t = now()
        val next = _notes.value.reminders.filter { !it.told && it.end > t }.minByOrNull { it.from }
        if (next == null) { alarms.cancel(wake(WINDOW)); alarms.cancel(wake(IDLE)); return@synchronized }
        alarms.setWindow(AlarmManager.RTC_WAKEUP, next.from * 1000, WINDOW_SECS * 1000, wake(WINDOW))
        // Je weiter weg, desto grösser darf die Verspätung werden: gut die Hälfte der Wartezeit, höchstens eine Stunde.
        val last = maxOf(next.from, next.start - LEAD)
        val at = if (last <= t) t else maxOf(t + (last - t) * 4 / 7, last - 3600)
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at * 1000, wake(IDLE))
    }

    private fun wake(action: String) = PendingIntent.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    // ---- Melden ----

    /** Darf das Handy etwas zeigen, wenn die App zu ist? */
    fun allowed() = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
        // In den Einstellungen lassen sich auch nur die Erinnerungen abschalten.
        context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    /**
     * Was von einer Erinnerung zu lesen ist: Überschrift und Satz.
     * Schaut gerade ein Kind, erfährt es nicht, was jemand anderes sehen will. Was für Erwachsene ist, steht nirgends ausgeschrieben.
     */
    fun words(r: Reminder): Pair<String, String> {
        val n = _notes.value
        val time = if (r.start > now()) "Beginnt um ${clock(r.start)}" else "Läuft seit ${clock(r.start)}"
        if (r.adult || r.owner != n.active && n.people[n.active]?.child != false) return "Eine Sendung ${if (r.start > now()) "beginnt gleich" else "hat begonnen"}" to (person(r)?.let { "Erinnerung für $it" } ?: if (r.owner == n.active) "Du wolltest erinnert werden" else "Erinnerung aus einem anderen Profil")
        return r.title to "$time ${station(r.name)}" + if (r.owner != n.active) person(r)?.let { " · für $it" }.orEmpty() else ""
    }

    /** Wem sie gehört, falls das nicht ohnehin klar ist. */
    fun person(r: Reminder) = _notes.value.let { n -> n.people[r.owner]?.name?.takeIf { r.owner != n.active && it != Family.DEFAULT_NAME } }

    // Die Erlaubnis prüft allowed(). Verlangt wird sie auf dem Handy: In den anderen Apps ist das hier nie in Gebrauch.
    @SuppressLint("MissingPermission", "NotificationPermission")
    private fun post(r: Reminder, quietly: Boolean = false) {
        if (!allowed()) return
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Erinnerungen an Sendungen", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(context, r.id.hashCode(), Intent(context, MainActivity::class.java).setAction("app.meinplayer.ERINNERUNG").putExtra(EXTRA, r.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val (title, text) = words(r)
        fun builder(title: String, text: String?) = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_bell_on).setContentTitle(title).setContentText(text)
        manager.notify(
            r.id, NOTIFICATION,
            builder(title, text).setContentIntent(open).addAction(R.drawable.ic_play, "Einschalten", open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH).setOnlyAlertOnce(quietly).setSilent(quietly)
                // Wer den Inhalt auf dem Sperrbildschirm ausblendet, sieht auch hier keinen Titel.
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(builder("Eine Sendung beginnt gleich", null).build())
                .setWhen(r.start * 1000).setTimeoutAfter(((r.end - now()) * 1000).coerceAtLeast(1000)).build(),
        )
    }

    private fun withdraw(r: Reminder) { NotificationManagerCompat.from(context).cancel(r.id, NOTIFICATION); unseen.update { it - r.id }; hide(r) }

    fun hide(r: Reminder) = _banner.update { all -> all.filter { it.id != r.id } }

    /** Weggelegt. Gehört sie jemand anderem, bleibt sie für ihn leise bei den Benachrichtigungen: Ein Kind soll Papas Erinnerung nicht verschwinden lassen. */
    fun close(r: Reminder) { hide(r); if (r.owner != _notes.value.active) post(r, quietly = true) }

    /** Niemand hat geantwortet. Vielleicht war gerade niemand im Zimmer: Dann findet er sie später bei den Benachrichtigungen. */
    fun fade(r: Reminder) { hide(r); if (_notes.value.reminders.any { it.id == r.id }) post(r, quietly = true) }

    /** Was fällig wurde oder dastand, während die App nicht zu sehen war. */
    private val unseen = MutableStateFlow<Set<String>>(emptySet())

    /** Die App geht aus dem Blick, während ihr Hinweis noch dasteht: Dann bleibt er als stille Benachrichtigung da. */
    fun leave() { val open = _banner.getAndUpdate { emptyList() }; unseen.update { it + open.map(Reminder::id) }; open.forEach { post(it, quietly = true) } }

    /**
     * Die App ist wieder zu sehen, vielleicht nur nach dem Auf- oder Zuklappen: Kurz nach Beginn steht der Hinweis dann wieder da.
     * Durfte sich das Handy nicht melden, sagt sie es auch später noch, solange die Sendung läuft. Weggewischtes kommt nicht zurück.
     */
    fun back() {
        val ids = unseen.getAndUpdate { emptySet() }
        if (ids.isEmpty()) return
        val shown = if (allowed()) runCatching { NotificationManagerCompat.from(context).activeNotifications.mapTo(HashSet()) { it.tag } }.getOrDefault(emptySet()) else null
        val t = now()
        val again = _notes.value.reminders.filter { it.id in ids && it.told && it.end > t && (shown == null || it.id in shown && t < it.start + LEAD) }
        again.forEach { NotificationManagerCompat.from(context).cancel(it.id, NOTIFICATION) }
        _banner.update { all -> all + again.filter { a -> all.none { it.id == a.id } } }
    }

    // ---- Antippen ----

    fun tapped(id: String) {
        val r = _notes.value.reminders.firstOrNull { it.id == id && it.told } ?: return
        withdraw(r)
        _wanted.value = r
    }

    /** Eingeschaltet: Sie hat ihren Dienst getan. */
    fun done(r: Reminder) = remove(r.id)

    /** Doch nicht. Die Erinnerung selbst bleibt bis zum Ende der Sendung: Vielleicht gehört sie jemand anderem. */
    fun leaveIt() { _wanted.getAndUpdate { null }?.let(::close) }

    private val _permit = MutableStateFlow(false)
    /** Jetzt ist der Moment, nach der Erlaubnis zu fragen: Gerade wollte jemand erinnert werden. */
    val permit: StateFlow<Boolean> = _permit.asStateFlow()
    /** @return false, wenn schon einmal gefragt wurde; Android fragt nicht beliebig oft */
    fun permitNow(): Boolean { if (_notes.value.asked) return false; asked(); _permit.value = true; return true }
    fun permitted() { _permit.value = false }

    // ---- Mitgehen ----

    /** Solange die App läuft, hält sie sich an Profile, Freigaben und neues Programm. */
    fun follow(graph: Graph) {
        visible = { graph.sync.seen && !graph.player.inPip && graph.repository.session.value is SessionState.LoggedIn }
        val others = graph.user.renamed
        graph.user.renamed = { ids -> others(ids); rename(ids) }
        people(graph.user.family.value)
        personal = PersonalSync(graph.user, graph.spielbuch) { id, all -> change { n -> n.copy(searches = if (all.isEmpty()) n.searches - id else n.searches + (id to all)) } }.also { it.follow(graph.scope, _notes.value.searches) }
        graph.scope.launch { graph.user.family.map { f -> f.active.id to f.profiles.map { Triple(it.id, it.name, it.child) } }.distinctUntilChanged().collect { guarded { people(graph.user.family.value) } } }
        // Die Fernbedienung erinnert an nichts: Sie stellt darum auch keine Wecker. Am Fernseher geht es hier nur um die letzten Suchen.
        if (graph.remote || !BuildConfig.V4) return
        graph.scope.launch {
            combine(graph.user.family.map { f -> f.profiles.map { Triple(it.id, it.child to it.access, it.data.settings.hideAdult) } }.distinctUntilChanged(), graph.repository.catalog) { _, c -> c }
                .collectLatest { c -> if (c != null) guarded { withContext(Dispatchers.Default) { prune(graph.user.family.value, c) } } }
        }
        val guide = graph.repository.programGuide
        graph.scope.launch {
            combine(guide.state.map { it.version }.distinctUntilChanged(), graph.repository.catalog) { _, c -> c }
                .collectLatest { c -> if (c != null) guarded { moved(c.channels) { if (guide.knows(it)) guide.programs(it) else emptyList() } } }
        }
        // Wird eine App zwangsweise beendet, löscht Android ihre Wecker.
        scope.launch { check() }
    }

    internal fun people(f: Family) {
        val before = _notes.value
        change { n ->
            val people = f.profiles.associate { it.id to Person(it.name, it.child) }
            n.copy(active = f.active.id, people = people, searches = n.searches.filterKeys { people[it]?.child == false })
        }
        drop { r -> f.profiles.none { it.id == r.owner } }
        // Jetzt schaut jemand anderes: Was schon gemeldet ist, darf ihm nicht mehr verraten als erlaubt.
        if (before.active != f.active.id) {
            val open = runCatching { NotificationManagerCompat.from(context).activeNotifications.mapTo(HashSet()) { it.tag } }.getOrDefault(emptySet())
            _notes.value.reminders.filter { it.id in open }.forEach { post(it, quietly = true) }
        }
    }

    internal fun rename(ids: Map<String, String>) = change { n ->
        fun to(id: String) = ids[id] ?: id
        n.copy(active = to(n.active), people = n.people.mapKeys { to(it.key) }, reminders = n.reminders.map { it.copy(owner = to(it.owner)) }, searches = n.searches.mapKeys { to(it.key) })
    }

    /** Was einem Profil inzwischen nicht mehr erlaubt ist, verschwindet. */
    internal fun prune(f: Family, catalog: Catalog) {
        if (_notes.value.reminders.isEmpty()) return
        val channels = catalog.channels.associateBy { it.key }
        val rules = f.profiles.filter { it.child }.associate { it.id to KidsPolicy(it.access, catalog) }
        drop { r ->
            // Fehlt der Sender gerade nur in der Liste, entscheidet sich erst beim Antippen, ob es ihn noch gibt.
            val channel = channels[r.channel] ?: return@drop false
            val p = f.profiles.firstOrNull { it.id == r.owner } ?: return@drop true
            channel.adult && p.data.settings.hideAdult || rules[p.id]?.let { !it.allows(channel) || p.access.daytimeOnly && !KidsPolicy.daytime(r.start) } == true
        }
    }

    /** Neues Programm: Dieselbe Sendung auf demselben Sender, nur etwas früher oder später? Dann geht die Erinnerung mit. */
    internal suspend fun moved(channels: List<LiveChannel>, programs: suspend (LiveChannel) -> List<Program>) {
        val open = _notes.value.reminders.filter { it.end > now() }
        if (open.isEmpty()) return
        val byKey = channels.associateBy { it.key }
        val t = now()
        val new = open.groupBy { it.channel }.flatMap { (key, all) ->
            val list = byKey[key]?.let { programs(it) }.orEmpty()
            // Zwei Folgen hintereinander heissen gleich: Jede Erinnerung bekommt ihre eigene, die frühere die frühere.
            val taken = HashSet<Pair<String, Long>>()
            all.sortedBy { it.start }.mapNotNull { r ->
                val p = list.filter { it.end > t && abs(it.start - r.start) <= SHIFT && sameTitle(it.title, r.title) && (r.owner to it.start) !in taken }.minByOrNull { abs(it.start - r.start) }
                if (p != null) taken += r.owner to p.start
                if (p == null || p.start == r.start && p.end == r.end) return@mapNotNull null
                // Schon gemeldet, aber nun erst viel später: Dann noch einmal, wenn es so weit ist.
                r.id to r.copy(start = p.start, end = p.end, told = r.told && p.start - r.start < 600)
            }
        }.toMap()
        if (new.isEmpty()) return
        change { n -> n.copy(reminders = n.reminders.map { new[it.id]?.let { m -> it.copy(start = m.start, end = m.end, told = it.told && m.told) } ?: it }) }
        new.values.filter { !it.told }.forEach(::withdraw)
        check()
    }

    companion object {
        const val EXTRA = "erinnerung"
        /** So lange vorher soll es sich melden. */
        const val LEAD = 2 * 60L
        /** Kürzere Fenster gewährt Android nicht. */
        const val WINDOW_SECS = 10 * 60L
        const val EARLY = LEAD + WINDOW_SECS
        /** Je Profil. Wer mehr braucht, will eigentlich eine Programmzeitschrift. */
        const val LIMIT = 40
        private const val SHIFT = 90 * 60L
        private const val CHANNEL = "erinnerungen"
        private const val NOTIFICATION = 4712
        internal const val WINDOW = "app.meinplayer.WECKER"
        internal const val IDLE = "app.meinplayer.WECKER_IM_SCHLAF"

        /** Quellen nennen Beginn und Titel nicht immer gleich. Überdecken sie sich zur Hälfte und passt der Titel, ist es dieselbe. */
        internal fun same(r: Reminder, p: Program) = abs(r.start - p.start) * 2 < minOf(r.end - r.start, p.end - p.start) && sameTitle(r.title, p.title)

        private fun sameTitle(a: String, b: String): Boolean {
            val x = Names.key(a); val y = Names.key(b)
            return x == y || minOf(x.length, y.length) >= 4 && (x.startsWith(y) || y.startsWith(x))
        }

        /** „im Ersten“, „im ZDF“, „auf RTL“ */
        internal fun station(name: String) = when {
            name.equals("Das Erste", true) || name.equals("ARD", true) -> "im Ersten"
            name in setOf("ZDF", "KiKA") || Regex("(WDR|NDR|MDR|SWR|HR|RBB|BR)( .*)?", RegexOption.IGNORE_CASE).matches(name) -> "im $name"
            else -> "auf $name"
        }
    }
}

/** Wird geweckt: zur Zeit einer Sendung, nach dem Einschalten, nach einem Update und wenn jemand die Uhr stellt oder verreist. In jedem Fall ist dasselbe zu tun. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Alles andere hat jemand anders geschickt.
        if (intent.action !in REASONS) return
        val app = context.applicationContext as? App ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO + app.box.handler).launch { try { app.reminders.run { check(); save() } } finally { pending?.finish() } }
    }
    private companion object { val REASONS = setOf(Reminders.WINDOW, Reminders.IDLE, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED) }
}
