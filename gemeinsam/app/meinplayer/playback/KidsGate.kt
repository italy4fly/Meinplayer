package app.meinplayer.playback

import app.meinplayer.core.Catalog
import app.meinplayer.core.KidsAccess
import app.meinplayer.core.KidsPolicy
import app.meinplayer.data.Repository
import app.meinplayer.data.UserStore
import java.time.LocalDate
import java.time.ZoneId

/** Was im Kinderprofil laufen darf. Jede Wiedergabe kommt hier vorbei. */
class KidsGate(private val user: UserStore, private val repository: Repository) {
    private var policy: Triple<KidsAccess, Catalog?, KidsPolicy>? = null

    /**
     * Zweites Schloss hinter den gefilterten Listen: Hier kommt alles vorbei, auch Wiederholen, nächste Folge und Zurückkehren in die App.
     * Liefert den Grund, warum etwas in diesem Profil nicht läuft.
     */
    fun blocked(item: Playable): String? {
        val profile = user.active
        if (!profile.child) return null
        val catalog = repository.catalog.value
        val rules = policy?.takeIf { it.first == profile.access && it.second === catalog }?.third
            ?: KidsPolicy(profile.access, catalog ?: Catalog()).also { policy = Triple(profile.access, catalog, it) }
        val allowed = when (item) {
            is Playable.Live -> rules.allows(item.channel)
            is Playable.CatchUp -> rules.allows(item.channel)
            is Playable.Film -> rules.allows(item.movie)
            is Playable.Show -> rules.allows(item.series)
            is Playable.External -> false
        }
        return when {
            !allowed -> "Das ist hier nicht freigegeben. Frag Mama oder Papa."
            !profile.access.daytimeOnly -> null
            item is Playable.Live && !KidsPolicy.daytime(System.currentTimeMillis() / 1000) -> BEDTIME
            item is Playable.CatchUp && !KidsPolicy.daytime(item.program.start, item.program.end) -> "Diese Sendung lief am Abend. Such dir eine vom Tag aus."
            else -> null
        }
    }

    fun needsGenre(item: Playable): Boolean = user.active.child && policy?.third?.let {
        when (item) { is Playable.Film -> it.needsGenre(item.movie); is Playable.Show -> it.needsGenre(item.series); else -> false }
    } == true

    /** Schlägt das Genre in den Details nach. */
    suspend fun withGenre(item: Playable): Playable = when (item) {
        is Playable.Film -> item.copy(movie = item.movie.copy(genre = repository.movieDetails(item.movie.id)?.genre.orEmpty()))
        is Playable.Show -> item.copy(series = item.series.copy(genre = repository.seriesDetails(item.series.id)?.genre.orEmpty()))
        else -> item
    }

    companion object {
        const val BEDTIME = "Für heute ist Sendeschluss. Filme und Serien gehen weiter."

        fun untilEvening(): Long =
            (LocalDate.now().atTime(20, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() - System.currentTimeMillis()).coerceAtLeast(0)
    }
}
