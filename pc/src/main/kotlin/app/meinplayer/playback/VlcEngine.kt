package app.meinplayer.playback

import app.meinplayer.Graph
import app.meinplayer.Log
import app.meinplayer.onWindows
import com.sun.jna.NativeLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer
import uk.co.caprica.vlcj.player.embedded.videosurface.CallbackVideoSurface
import uk.co.caprica.vlcj.player.embedded.videosurface.VideoSurfaceAdapters
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormat
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormatCallbackAdapter
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.RenderCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.format.RV32BufferFormat
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Der Kern von VLC. Er bringt alle Formate mit, auch Dolby-Ton.
 * Jeder Befehl läuft auf einem eigenen Faden: Einen hängenden Stream zu schließen kann Sekunden dauern, das Fenster darf dabei nicht einfrieren.
 */
class VlcEngine(private val scope: CoroutineScope, private val library: File?) : Engine {
    override var listener: Engine.Listener? = null
    override val picture = Picture()
    override val broken = MutableStateFlow<String?>(null)
    override val tracks = MutableStateFlow(TrackList())

    private val vlc = Executors.newSingleThreadExecutor { Thread(it, "VLC").apply { isDaemon = true } }
    private var factory: MediaPlayerFactory? = null
    private var player: EmbeddedMediaPlayer? = null

    /** Nummer des gewünschten Streams. Was noch vom vorigen kommt, gilt nicht mehr. */
    @Volatile private var wanted = 0
    /** Nummer des Streams, der in VLC gerade offen ist. */
    @Volatile private var opened = 0
    @Volatile private var volume = 100
    @Volatile private var muted = false

    init { command { start() } }

    private fun start() = try {
        library?.let { NativeLibrary.addSearchPath("libvlccore", it.path); NativeLibrary.addSearchPath("libvlc", it.path) }
        val made = MediaPlayerFactory(
            null as uk.co.caprica.vlcj.factory.discovery.NativeDiscovery?,
            // Entschlüsselt wird ohne Grafikkarte: Normales Fernsehen schafft jeder PC, und Treiberfehler bleiben außen vor.
            "--quiet", "--no-video-title-show", "--no-snapshot-preview", "--no-osd", "--no-stats", "--no-metadata-network-access", "--avcodec-hw=none",
            // Zeilensprung kommt im Fernsehen noch oft vor.
            "--deinterlace=-1", "--deinterlace-mode=yadif2x", "--no-sub-autodetect-file",
        )
        factory = made
        val p = made.mediaPlayers().newEmbeddedMediaPlayer()
        p.events().addMediaPlayerEventListener(events)
        p.videoSurface().set(CallbackVideoSurface(Format(), screen, true, VideoSurfaceAdapters.getVideoSurfaceAdapter()))
        player = p
        Log.write("VLC ${made.application().version()} bereit")
    } catch (e: Throwable) {
        Log.error("VLC startet nicht", e)
        broken.value = "Der eingebaute Player startet nicht. Entferne MeinPlayer-PC in Windows und installiere es neu."
    }

    private fun command(action: () -> Unit) {
        if (!vlc.isShutdown) vlc.execute { try { action() } catch (e: Throwable) { Log.error("Befehl an VLC", e) } }
    }

    /** Größer als Full HD wird verkleinert: Mehr sieht im Fenster niemand, und es kostet viermal so viel Rechenzeit. */
    private class Format : BufferFormatCallbackAdapter() {
        override fun getBufferFormat(width: Int, height: Int): BufferFormat {
            val by = minOf(1f, 1920f / width, 1080f / height)
            // Gerade Zahlen vertragen alle Umwandler.
            return RV32BufferFormat((width * by).roundToInt().coerceAtLeast(2) / 2 * 2, (height * by).roundToInt().coerceAtLeast(2) / 2 * 2)
        }
    }

    private val screen = object : RenderCallback {
        override fun lock(mediaPlayer: MediaPlayer) = Unit
        override fun display(mediaPlayer: MediaPlayer, nativeBuffers: Array<ByteBuffer>, bufferFormat: BufferFormat, displayWidth: Int, displayHeight: Int) = show(nativeBuffers[0], bufferFormat)
        override fun unlock(mediaPlayer: MediaPlayer) = Unit
    }

    private fun show(buffer: ByteBuffer, format: BufferFormat) {
        if (opened != wanted) return
        picture.write(format.width, format.height) { target ->
            buffer.rewind()
            val line = format.width * 4
            val pitch = format.pitches[0]
            if (pitch == line) buffer.get(target, 0, minOf(target.size, buffer.remaining()))
            else for (y in 0 until format.height) { buffer.position(y * pitch); buffer.get(target, y * line, line) }
        }
    }

    // Meldungen kommen auf einem Faden von VLC. Von dort darf man VLC nicht selbst aufrufen, darum geht alles erst zum Hauptfaden.
    private fun tell(action: Engine.Listener.() -> Unit) {
        val from = opened
        scope.launch { if (from == wanted) listener?.action() }
    }

    private val events = object : MediaPlayerEventAdapter() {
        override fun buffering(p: MediaPlayer, newCache: Float) = tell { onBuffering(newCache) }
        override fun playing(p: MediaPlayer) { tell { onPlaying() }; sound(); list() }
        override fun paused(p: MediaPlayer) = tell { onPaused() }
        override fun timeChanged(p: MediaPlayer, newTime: Long) = tell { onTime(newTime) }
        override fun lengthChanged(p: MediaPlayer, newLength: Long) = tell { onLength(newLength) }
        override fun finished(p: MediaPlayer) = tell { onEnd() }
        override fun error(p: MediaPlayer) = tell { onError() }
        override fun elementaryStreamAdded(p: MediaPlayer, type: uk.co.caprica.vlcj.media.TrackType, id: Int) = list()
        override fun elementaryStreamSelected(p: MediaPlayer, type: uk.co.caprica.vlcj.media.TrackType, id: Int) = list()
    }

    /** Lautstärke merkt sich VLC erst, wenn der Ton läuft. */
    private fun sound() = command { player?.audio()?.run { setVolume(volume); isMute = muted } }

    private fun list() = command {
        val p = player ?: return@command
        val from = opened
        val languages = p.media().info()?.run { audioTracks().map { it.id() to it.language() } + textTracks().map { it.id() to it.language() } }.orEmpty().toMap()
        fun of(all: List<uk.co.caprica.vlcj.player.base.TrackDescription>) = all.filter { it.id() >= 0 }.map { Track(it.id(), it.description().orEmpty(), languages[it.id()]?.takeIf { l -> l.isNotBlank() && l != "und" }) }
        p.media().info()?.videoTracks()?.firstOrNull()?.let { v ->
            val pixel = if (v.sampleAspectRatio() > 0 && v.sampleAspectRatioBase() > 0) v.sampleAspectRatio().toFloat() / v.sampleAspectRatioBase() else 1f
            if (v.width() > 0 && v.height() > 0 && from == wanted) picture.shape = v.width() * pixel / v.height()
        }
        val now = TrackList(of(p.audio().trackDescriptions()), p.audio().track(), of(p.subpictures().trackDescriptions()), p.subpictures().track())
        scope.launch { if (from == wanted) tracks.value = now }
    }

    override fun open(url: String, startMs: Long, live: Boolean) {
        val number = ++wanted
        tracks.value = TrackList()
        picture.clear()
        command {
            // Beim schnellen Umschalten ist der Wunsch schon überholt.
            if (number != wanted) return@command
            val p = player ?: return@command
            p.controls().stop()
            opened = number
            val options = buildList {
                add(":network-caching=${if (live) 1500 else 2500}")
                // Als Startoption nimmt VLC das nicht an.
                add(":http-user-agent=${Graph.USER_AGENT}")
                add(":audio-language=de,deu,ger")
                add(":sub-language=none")
                if (live) add(":http-reconnect")
                if (startMs > 0) add(":start-time=${startMs / 1000}")
            }
            if (!p.media().play(url, *options.toTypedArray())) tell { onError() }
        }
    }

    override fun close() {
        wanted++
        tracks.value = TrackList()
        picture.clear()
        command { player?.controls()?.stop() }
    }

    override fun pause(on: Boolean) = command { player?.controls()?.setPause(on) }
    override fun seek(ms: Long, of: Long) = command {
        val p = player ?: return@command
        // Ohne Länge im Stream findet VLC keine Zeit, wohl aber einen Anteil.
        if (p.status().length() > 0 || of <= 0) p.controls().setTime(ms) else p.controls().setPosition((ms.toFloat() / of).coerceIn(0f, 1f))
    }
    override fun volume(percent: Int, muted: Boolean) { volume = percent; this.muted = muted; sound() }
    override fun audio(id: Int) { command { player?.audio()?.setTrack(id) }; list() }
    override fun subtitles(id: Int) { command { player?.subpictures()?.setTrack(id) }; list() }

    override fun release() {
        wanted++
        listener = null
        command { player?.run { controls().stop(); release() }; player = null; factory?.release(); factory = null }
        vlc.shutdown()
        // Ein hängender Stream darf das Beenden nicht aufhalten.
        vlc.awaitTermination(3, TimeUnit.SECONDS)
    }

    companion object {
        /** Der mitgelieferte Kern; außerhalb von Windows der des Systems. */
        fun bundled(): File? = System.getProperty("compose.application.resources.dir")?.let { File(it, "vlc") }?.takeIf { onWindows && it.isDirectory }
    }
}
