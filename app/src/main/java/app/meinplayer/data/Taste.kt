package app.meinplayer.data

import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Recommender
import app.meinplayer.core.Signal
import app.meinplayer.core.Suggestions
import app.meinplayer.core.Title

/** Alles Persönliche der Startseite, fertig ausgerechnet. */
class HomePicks(val suggestions: Suggestions, val habits: List<LiveChannel>)

object Taste {
    fun picks(library: Library, user: UserData, now: Long = System.currentTimeMillis() / 1000): HomePicks {
        val signals = signals(user, now)
        val started = user.progress.map { (key, p) -> p.seriesId?.let(Keys::series) ?: key }
        val hidden = (started + user.dismissed + user.favorites).toSet()
        return HomePicks(
            Recommender.suggest(library.titles, signals, hidden, now),
            Recommender.habits(user.views, now).mapNotNull(library.channelByKey::get),
        )
    }

    internal fun signals(user: UserData, now: Long): List<Signal> {
        // Eine Serie zählt einmal, egal wie viele Folgen gesehen wurden.
        val watched = user.progress.entries.groupBy { (key, p) -> p.seriesId?.let(Keys::series) ?: key }.mapNotNull { (key, l) ->
            val weight = when (val best = l.maxOf { it.value.fraction }) { in 0.7f..1f -> 1.0; in 0.25f..best -> 0.6; else -> return@mapNotNull null }
            Signal(key, weight, l.maxOf { it.value.updatedAt } / 1000)
        }
        val known = watched.filter { it.weight >= 0.8 }.mapTo(HashSet()) { it.key }
        val liked = user.favorites.filter { !it.startsWith("live:") && it !in known }.map { Signal(it, 0.8, now, favorite = true) }
        val likedKeys = liked.mapTo(HashSet()) { it.key }
        return watched.filter { it.key !in likedKeys } + liked
    }
}
