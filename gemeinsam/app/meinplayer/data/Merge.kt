package app.meinplayer.data

import app.meinplayer.core.CategoryRule
import app.meinplayer.core.ChannelView
import app.meinplayer.core.HomeLink
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Wann zuletzt woran gedreht wurde (Millisekunden seit 1970). Damit wissen zwei Geräte bei jedem einzelnen Eintrag, welche Fassung die neuere ist.
 * Steht ein Zeitpunkt da, der Eintrag selbst aber nicht, wurde er entfernt – sonst brächte ihn das andere Gerät zurück.
 */
@Serializable
data class Marks(
    val favorites: Map<String, Long> = emptyMap(),
    val recent: Map<String, Long> = emptyMap(),
    val dismissed: Map<String, Long> = emptyMap(),
    val variants: Map<String, Long> = emptyMap(),
    /** Aus "Weiterschauen" entfernt. */
    val cleared: Map<String, Long> = emptyMap(),
    val settings: Long = 0,
    val look: Long = 0,
    val access: Long = 0,
)

/** Was die Geräte voneinander wissen dürfen. Zugangsdaten, Fernseher und Einstellungen des Geräts gehören nicht dazu. */
@Serializable
data class Shared(
    val profiles: List<Profile>,
    val removed: Map<String, Long> = emptyMap(),
    val rules: Map<String, CategoryRule> = emptyMap(),
    val ruleMarks: Map<String, Long> = emptyMap(),
    val pin: PinHash? = null,
    val pinMark: Long = 0,
) {
    fun bytes() = json.encodeToString(this).toByteArray()
    fun digest() = HomeLink.digest(bytes())

    companion object {
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        fun of(bytes: ByteArray): Shared = json.decodeFromString(String(bytes))
    }
}

private const val YEAR = 365L * 86_400_000
private const val RECENT = 20
private const val DISMISSED = 300
private const val PROGRESS = 500
private const val VIEWS = 500

// ---- Zeitpunkte setzen ----

/** Jünger als alles, was über diesen Eintrag bekannt ist – auch wenn die Uhr eines Geräts falsch geht. */
private fun later(now: Long, known: Long?) = maxOf(now, (known ?: 0) + 1)

private fun stamp(old: List<String>, new: List<String>, marks: Map<String, Long>, now: Long): Map<String, Long> {
    if (old == new) return marks
    val before = old.toHashSet()
    val after = new.toHashSet()
    val moved = new.filter { it !in before } + old.filter { it !in after } + listOfNotNull(new.firstOrNull()?.takeIf { it != old.firstOrNull() && it in before && old.size <= new.size })
    return marks + moved.map { it to later(now, marks[it]) }
}

private fun <T> stamp(old: Map<String, T>, new: Map<String, T>, marks: Map<String, Long>, now: Long): Map<String, Long> =
    if (old == new) marks else marks + (old.keys + new.keys).filter { old[it] != new[it] }.map { it to later(now, marks[it]) }

/** Vergleicht vorher und nachher und schreibt auf, was sich geändert hat. */
internal fun Family.stamped(old: Family, now: Long): Family {
    if (this === old) return this
    val before = old.profiles.associateBy { it.id }
    return copy(
        profiles = profiles.map { p ->
            val o = before[p.id] ?: return@map p.first(now)
            if (o === p) return@map p
            val m = p.marks
            val a = o.data
            var b = p.data
            // Eine Stelle, die dieses Gerät gerade gespeichert hat, ist immer die neueste.
            fun known(k: String, v: Progress) = maxOf(m.cleared[k] ?: 0, a.progress[k]?.updatedAt ?: 0, v.seriesId?.let { a.hiddenSeries[it] } ?: 0)
            val fresh = if (a.progress === b.progress) emptyMap() else b.progress.filter { (k, v) -> a.progress[k] != v && v.updatedAt <= known(k, v) }
            if (fresh.isNotEmpty()) b = b.copy(progress = b.progress + fresh.mapValues { (k, v) -> v.copy(updatedAt = known(k, v) + 1) })
            p.copy(
                data = b,
                marks = m.copy(
                    favorites = stamp(a.favorites, b.favorites, m.favorites, now),
                    recent = stamp(a.recentChannels, b.recentChannels, m.recent, now).filterKeys { it in b.recentChannels },
                    dismissed = stamp(a.dismissed, b.dismissed, m.dismissed, now).filterKeys { it in b.dismissed },
                    variants = stamp(a.variants, b.variants, m.variants, now),
                    settings = if (a.settings.common() == b.settings.common()) m.settings else later(now, m.settings),
                    look = if (o.face() == p.face()) m.look else later(now, m.look),
                    access = if (o.access == p.access) m.access else later(now, m.access),
                ),
            )
        },
        removed = removed + before.keys.filter { id -> profiles.none { it.id == id } && id !in removed }.map { it to now },
        ruleMarks = stamp(old.rules, rules, ruleMarks, now),
        pinMark = if (old.pin == pin) pinMark else later(now, pinMark),
    )
}

/** Ein Profil ohne Zeitpunkte, neu oder aus einer älteren Version: Die bisherige Reihenfolge bleibt, jede echte Änderung zählt mehr. */
internal fun Profile.first(now: Long = 0): Profile {
    fun fill(list: List<String>, marks: Map<String, Long>) = marks + list.mapIndexedNotNull { i, k -> if (k in marks) null else k to (list.size - i).toLong() }
    return copy(
        marks = marks.copy(
            favorites = fill(data.favorites, marks.favorites), recent = fill(data.recentChannels, marks.recent), dismissed = fill(data.dismissed, marks.dismissed),
            variants = marks.variants + data.variants.keys.filter { it !in marks.variants }.map { it to 1L },
            settings = maxOf(marks.settings, now), look = maxOf(marks.look, now), access = maxOf(marks.access, now),
        ),
    )
}

internal fun Family.first() = copy(profiles = profiles.map { it.first() }, ruleMarks = ruleMarks + rules.keys.filter { it !in ruleMarks }.map { it to 1L })

/** Nur was für jedes Gerät gleich gelten soll. */
private fun Settings.common() = Settings(hideAdult = hideAdult, autoNext = autoNext)
private fun Profile.face() = Triple(name, color, look)

// ---- Zusammenführen ----

private fun merge(la: List<String>, ma: Map<String, Long>, lb: List<String>, mb: Map<String, Long>, max: Int): Pair<List<String>, Map<String, Long>> {
    val a = la.toHashSet()
    val b = lb.toHashSet()
    val marks = HashMap<String, Long>()
    val list = ArrayList<String>()
    for (k in ma.keys + mb.keys + a + b) {
        val ta = ma[k] ?: if (k in a) 0 else -1
        val tb = mb[k] ?: if (k in b) 0 else -1
        marks[k] = maxOf(ta, tb)
        if (if (ta > tb) k in a else if (tb > ta) k in b else k in a || k in b) list += k
    }
    return list.sortedWith(compareBy({ -marks.getValue(it) }, { it })).take(max) to marks
}

private fun <T : Any> merge(a: Map<String, T>, ma: Map<String, Long>, b: Map<String, T>, mb: Map<String, Long>): Pair<Map<String, T>, Map<String, Long>> {
    val marks = HashMap<String, Long>()
    val out = HashMap<String, T>()
    for (k in ma.keys + mb.keys + a.keys + b.keys) {
        val ta = ma[k] ?: if (k in a) 0 else -1
        val tb = mb[k] ?: if (k in b) 0 else -1
        marks[k] = maxOf(ta, tb)
        (if (ta > tb) a[k] else if (tb > ta) b[k] else newer(0, a[k], 0, b[k]))?.let { out[k] = it }
    }
    return out to marks
}

/** Bei Gleichstand muss auf beiden Geräten dasselbe herauskommen, egal wer fragt. */
private fun <T> newer(ta: Long, a: T, tb: Long, b: T): T = if (ta != tb) (if (ta > tb) a else b) else if (a == null) b else if (b == null || a.toString() >= b.toString()) a else b

private fun merge(a: Profile, b: Profile): Profile {
    val m = a.marks
    val n = b.marks
    val (favorites, favoriteMarks) = merge(a.data.favorites, m.favorites, b.data.favorites, n.favorites, Int.MAX_VALUE)
    val (recent, recentMarks) = merge(a.data.recentChannels, m.recent, b.data.recentChannels, n.recent, RECENT)
    val (dismissed, dismissedMarks) = merge(a.data.dismissed, m.dismissed, b.data.dismissed, n.dismissed, DISMISSED)
    val (variants, variantMarks) = merge(a.data.variants, m.variants, b.data.variants, n.variants)
    val cleared = latest(m.cleared, n.cleared)
    val face = newer(m.look, a.face(), n.look, b.face())
    return Profile(
        a.id, face.first, face.second, a.child || b.child,
        UserData(
            favorites, recent,
            (a.data.progress.keys + b.data.progress.keys).associateWith { k -> val x = a.data.progress[k]; val y = b.data.progress[k]; newer(x?.updatedAt ?: -1, x, y?.updatedAt ?: -1, y)!! }.filter { (k, v) -> v.updatedAt > (cleared[k] ?: 0) },
            variants = variants, hiddenSeries = latest(a.data.hiddenSeries, b.data.hiddenSeries),
            settings = newer(m.settings, a.data.settings.common(), n.settings, b.data.settings.common()),
            views = (a.data.views + b.data.views).groupBy { it.key to it.startedAt }.map { (_, v) -> v.maxBy(ChannelView::secs) },
            dismissed = dismissed,
        ),
        newer(m.access, a.access, n.access, b.access), face.third,
        Marks(favoriteMarks, recentMarks, dismissedMarks, variantMarks, cleared, maxOf(m.settings, n.settings), maxOf(m.look, n.look), maxOf(m.access, n.access)),
    )
}

private fun <K> latest(a: Map<K, Long>, b: Map<K, Long>) = (a.keys + b.keys).associateWith { maxOf(a[it] ?: 0, b[it] ?: 0) }

/** Eindeutige Form: Haben zwei Geräte dasselbe, kommt Byte für Byte dasselbe heraus. */
private fun Profile.tidy(now: Long): Profile {
    fun Map<String, Long>.kept(present: Collection<String>) = present.toHashSet().let { p -> filter { (k, t) -> k in p || now - t < YEAR }.toSortedMap() }
    fun Map<String, Long>.only(present: Collection<String>) = present.toHashSet().let { p -> filterKeys { it in p }.toSortedMap() }
    val d = data
    val recent = d.recentChannels.sortedWith(compareBy({ -(marks.recent[it] ?: 0) }, { it })).take(RECENT)
    val dismissed = d.dismissed.sortedWith(compareBy({ -(marks.dismissed[it] ?: 0) }, { it })).take(DISMISSED)
    return copy(
        data = UserData(
            d.favorites.sortedWith(compareBy({ -(marks.favorites[it] ?: 0) }, { it })), recent,
            d.progress.entries.sortedWith(compareBy({ -it.value.updatedAt }, { it.key })).take(PROGRESS).associate { it.toPair() }.toSortedMap(),
            variants = d.variants.toSortedMap(), hiddenSeries = d.hiddenSeries.toSortedMap(), settings = d.settings.common(),
            views = d.views.sortedWith(compareBy({ -it.startedAt }, { it.key })).take(VIEWS), dismissed = dismissed,
        ),
        marks = marks.copy(marks.favorites.kept(d.favorites), marks.recent.only(recent), marks.dismissed.only(dismissed), marks.variants.kept(d.variants.keys), marks.cleared.kept(emptyList())),
    )
}

private fun Shared.tidy(now: Long) = copy(
    profiles = profiles.filter { it.id !in removed }.map { it.tidy(now) }.sortedBy { it.id }, removed = removed.toSortedMap(),
    pin = pin.takeIf { profiles.any { it.child && it.id !in removed } },
    rules = rules.toSortedMap(), ruleMarks = ruleMarks.filter { (k, t) -> k in rules || now - t < YEAR }.toSortedMap(),
)

fun Family.shared(now: Long = System.currentTimeMillis()) = Shared(profiles, removed, rules, ruleMarks, pin, pinMark).tidy(now)

fun merge(a: Shared, b: Shared, now: Long = System.currentTimeMillis()): Shared {
    val mine = a.profiles.associateBy { it.id }
    val theirs = b.profiles.associateBy { it.id }
    val removed = latest(a.removed, b.removed)
    val profiles = (mine.keys + theirs.keys).filter { it !in removed }.map { id -> val x = mine[id]; val y = theirs[id]; if (x == null) y!! else if (y == null) x else merge(x, y) }
    val (rules, ruleMarks) = merge(a.rules, a.ruleMarks, b.rules, b.ruleMarks)
    var pin = newer(a.pinMark, a.pin, b.pinMark, b.pin)
    // Solange es irgendwo ein Kinderprofil gibt, darf die Sperre nicht verschwinden.
    if (profiles.none { it.child }) pin = null else if (pin == null) pin = a.pin ?: b.pin
    return Shared(profiles, removed, rules, ruleMarks, pin, maxOf(a.pinMark, b.pinMark)).tidy(now)
}

/** Übernimmt den gemeinsamen Stand; was nur dieses Gerät betrifft, bleibt, wie es ist. */
internal fun Family.with(s: Shared): Family {
    val incoming = s.profiles.associateBy { it.id }
    fun take(new: Profile, old: Profile?) = new.copy(data = new.data.copy(settings = new.data.settings.copy(castMode = old?.data?.settings?.castMode ?: castMode, haptics = old?.data?.settings?.haptics ?: active.data.settings.haptics, intro = intro)))
    // Das offene Profil bleibt, auch wenn es woanders gelöscht wurde: Niemand soll mitten im Film hinausfallen.
    val kept = profiles.mapNotNull { p -> incoming[p.id]?.let { take(it, p) } ?: p.takeIf { it.id == active.id } }
    val all = kept + s.profiles.filter { n -> profiles.none { it.id == n.id } }.map { take(it, null) }
    return copy(
        profiles = all, removed = s.removed, rules = s.rules, ruleMarks = s.ruleMarks, pinMark = s.pinMark,
        pin = s.pin ?: pin.takeIf { all.any { it.child } }, introSeen = introSeen || all.size > 1,
    )
}
