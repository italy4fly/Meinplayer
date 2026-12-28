package app.meinplayer.playback

import app.meinplayer.core.ChannelView
import app.meinplayer.data.Progress
import app.meinplayer.data.UserStore
import app.meinplayer.sinceBoot

/** Merkt sich, was wie lange lief und wo es weitergeht. */
class Diary(private val user: UserStore) {
    private var viewing: Viewing? = null
    fun forget() { viewing = null }

    fun resumePosition(item: Playable): Long =
        if (item is Playable.Film || item is Playable.Show)
            user.data.value.progress[item.key]?.takeIf { !it.finished && it.positionMs > 30_000 }?.let { it.positionMs - 3_000 } ?: 0
        else 0

    private class Viewing(val key: String, val startedAt: Long, var last: Long) { var ms = 0L }

    /** Zählt nur, was wirklich lief – Zappen und Pausen verfälschen sonst die Gewohnheiten. */
    fun count(s: PlayState) {
        val key = (s.item as? Playable.Live)?.channel?.key
        val now = sinceBoot()
        // Morgens derselbe Sender wie am Vorabend ist ein neues Mal, auch wenn die App dazwischen nur schlief.
        if (viewing?.let { it.key != key || now - it.last > 30 * 60_000 } == true) viewing = null
        if (key == null || s.status != Status.PLAYING) return
        val v = viewing ?: Viewing(key, System.currentTimeMillis() / 1000, now).also { viewing = it }
        v.ms += (now - v.last).coerceAtMost(2_000)
        v.last = now
    }

    fun save(s: PlayState) {
        val item = s.item ?: return
        viewing?.takeIf { item is Playable.Live && it.key == item.channel.key && it.ms >= 180_000 }?.let { user.addView(ChannelView(it.key, it.startedAt, (it.ms / 1000).toInt())) }
        if (s.durationMs < 60_000 || s.positionMs < 5_000 || s.status == Status.ENDED || s.status == Status.LOADING && s.positionMs == 0L) return
        store(item, s.positionMs, s.durationMs)
    }

    /** Bis zum Ende gesehen. */
    fun finished(s: PlayState) {
        val item = s.item ?: return
        val duration = s.durationMs.takeIf { it > 0 } ?: user.data.value.progress[item.key]?.durationMs ?: return
        // Manche Anbieter zeigen statt des Films einen kurzen Hinweis, etwa "zu viele Verbindungen". Der zählt nicht als gesehen.
        val expected = (item as? Playable.Show)?.episode?.durationSecs?.times(1000L) ?: user.data.value.progress[item.key]?.durationMs ?: 0
        if (duration < 120_000 && (item is Playable.Film || expected > duration * 4)) return
        store(item, duration, duration)
    }

    /** Zuletzt von hier gemerkt. */
    private var stored: Pair<String, Long>? = null

    private fun store(item: Playable, position: Long, duration: Long) {
        // Eine seit gestern angehaltene Stelle ist nicht neu: Inzwischen hat vielleicht jemand am Fernseher weitergeschaut.
        if (stored?.let { it.first == user.active.id + item.key && kotlin.math.abs(it.second - position) < 1_000 } == true) return
        stored = user.active.id + item.key to position
        val now = System.currentTimeMillis()
        when (item) {
            is Playable.Film -> user.saveProgress(item.key, Progress(position, duration, now))
            is Playable.Show -> user.saveProgress(
                item.key,
                Progress(position, duration, now, item.series.id, item.episode.season, item.episode.number, item.episode.title, item.episode.extension),
            )
            else -> Unit
        }
    }
}
