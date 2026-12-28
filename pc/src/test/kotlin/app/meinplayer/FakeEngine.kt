package app.meinplayer

import app.meinplayer.playback.Engine
import app.meinplayer.playback.Picture
import app.meinplayer.playback.Track
import app.meinplayer.playback.TrackList
import kotlinx.coroutines.flow.MutableStateFlow

/** Merkt sich, was gespielt würde, und spielt auf Wunsch etwas vor. */
class FakeEngine : Engine {
    override var listener: Engine.Listener? = null
    override val picture = Picture()
    override val broken = MutableStateFlow<String?>(null)
    override val tracks = MutableStateFlow(TrackList())
    val calls = mutableListOf<String>()
    /** Offene Streams; mehr als einer wäre beim Anbieter einer zu viel. */
    var url: String? = null
    var start = 0L
    /** Läuft jeder Stream sofort? */
    var works: (String) -> Boolean = { true }
    var length = 5_400_000L

    override fun open(url: String, startMs: Long, live: Boolean) {
        this.url = url; start = startMs
        calls += "open ${url.substringAfterLast('/')} $startMs"
        if (!works(url)) return listener!!.onError()
        tracks.value = TrackList(listOf(Track(1, "Deutsch", "ger"), Track(2, "Englisch", "eng")), 1, listOf(Track(3, "Deutsch", "ger")), 3)
        picture.write(16, 9) { it.fill(-1) }
        listener!!.run { onPlaying(); if (!live && length > 0) onLength(length); onTime(startMs) }
    }
    override fun close() { url = null; calls += "close"; picture.clear() }
    override fun pause(on: Boolean) { calls += if (on) "pause" else "weiter"; if (on) listener!!.onPaused() else listener!!.onPlaying() }
    override fun seek(ms: Long, of: Long) { calls += "seek $ms" }
    override fun volume(percent: Int, muted: Boolean) { calls += "laut $percent $muted" }
    override fun audio(id: Int) { calls += "ton $id"; tracks.value = tracks.value.copy(audioId = id) }
    override fun subtitles(id: Int) { calls += "text $id"; tracks.value = tracks.value.copy(textId = id) }
    override fun release() { calls += "release" }
}
