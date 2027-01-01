package app.meinplayer

import app.meinplayer.data.Family
import app.meinplayer.data.Personal
import app.meinplayer.data.SpielbuchStore
import app.meinplayer.data.Timed
import app.meinplayer.data.UserStore
import app.meinplayer.data.guarded
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Was sonst noch auf allen Geräten eines Erwachsenen gleich ist: ob Tasten zu spüren sind und wonach er zuletzt gesucht hat.
 * Es reist im Spielbuch, weil ältere Geräte neue Felder bei den Profilen fallen liessen. Kinder hinterlassen hier nichts.
 * Alles läuft auf dem Hauptfaden, nur das Buch kann auch der Abgleich ändern.
 * @param show zeigt die letzten Suchen eines Profils auf diesem Gerät, die jüngste zuerst
 */
internal class PersonalSync(private val user: UserStore, private val store: SpielbuchStore, private val show: (String, List<String>) -> Unit) {
    /** Je Profil, was hier zuletzt galt. Steht im Profil etwas anderes, hat eben jemand den Schalter bewegt. */
    private val known = HashMap<String, Boolean>()
    private fun Family.adults() = profiles.filter { !it.child }.associate { it.id to it.data.settings.haptics }

    /** @param searches was dieses Gerät schon vor 4.8 wusste */
    fun follow(scope: CoroutineScope, searches: Map<String, List<String>>) {
        bring(searches)
        known += user.family.value.adults()
        scope.launch { combine(user.family.map { it.adults() }.distinctUntilChanged(), store.book.map { it.people }.distinctUntilChanged()) { _, _ -> }.collect { guarded { settle() } } }
    }

    /** Beim ersten Mal kommt mit, was schon da ist, aber mit so altem Zeitpunkt, dass jede spätere Änderung vorgeht. Die Vorgabe selbst sagt nichts. */
    private fun bring(searches: Map<String, List<String>>) {
        val adults = user.family.value.adults()
        val people = store.book.value.people
        // Einmal genügt: Ein neues Profil von einem anderen Gerät hat hier zuerst die Einstellung dessen, der gerade schaut.
        val first = people.values.none { it.haptics != null }
        adults.forEach { (id, on) ->
            val p = people[id] ?: Personal()
            if (first && !on) write(id) { it.copy(haptics = Timed(false, 1)) }
            val old = searches[id].orEmpty()
            if (p.searches.isEmpty() && p.cleared == 0L && old.isNotEmpty()) write(id) { it.copy(searches = old.mapIndexed { i, q -> q to (old.size - i).toLong() }.toMap()) }
        }
    }

    private fun write(id: String, edit: (Personal) -> Personal) = store.change { b -> b.copy(people = b.people + (id to edit(b.people[id] ?: Personal()))) }

    private fun feel(id: String, on: Boolean) = user.editProfile(id) { it.copy(data = it.data.copy(settings = it.data.settings.copy(haptics = on))) }

    private fun settle() {
        val people = store.book.value.people
        user.family.value.adults().forEach { (id, on) ->
            val p = people[id]
            val told = p?.haptics
            val before = known[id]
            // Eben erst hier angekommen, und niemand hat etwas eingestellt: Der Abgleich hat dann die Einstellung dessen eingesetzt, der hier gerade schaut. Es gilt die Vorgabe, so wie überall.
            if (before == null && told == null && !on) { known[id] = true; feel(id, true) }
            else if (before != null && before != on) { known[id] = on; write(id) { it.copy(haptics = Timed(on, store.later(it.haptics?.mark))) } }
            else if (told != null && told.value != on) { known[id] = told.value; feel(id, told.value) }
            else known[id] = on
            if (p != null) show(id, recent(p))
        }
    }

    private fun adult(id: String) = user.family.value.profiles.any { it.id == id && !it.child }
    private fun Personal.last() = maxOf(cleared, searches.values.maxOrNull() ?: 0)

    fun searched(id: String, q: String) { if (adult(id)) write(id) { p -> p.copy(searches = p.searches.filterKeys { !replaces(q, it) }.entries.sortedByDescending { it.value }.take(MOST - 1).associate { it.toPair() } + (q to store.later(p.last()))) } }

    /** „Vergessen“ gilt auch für Suchen, die ein anderes Gerät erst später bringt. */
    fun forget(id: String) { if (adult(id)) write(id) { p -> p.copy(searches = emptyMap(), cleared = store.later(p.last())) } }

    companion object {
        const val MOST = 6
        /** Dasselbe noch einmal, oder der Anfang davon, bei dem beim Tippen eine Pause war. */
        fun replaces(new: String, old: String) = old.equals(new, true) || new.startsWith(old, true) && old.length < 4

        /** Von zwei Geräten kommt manches doppelt. */
        fun recent(p: Personal): List<String> = p.searches.entries.filter { it.value > p.cleared }.sortedWith(compareBy({ -it.value }, { it.key })).map { it.key }
            .fold(emptyList<String>()) { all, q -> if (all.any { replaces(it, q) }) all else all + q }.take(MOST)
    }
}
