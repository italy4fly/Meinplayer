package app.meinplayer.spielen

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import app.meinplayer.BuildConfig
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Spielt den Stream so ab, wie er kommt: nichts wird aufgenommen oder aufgehoben. Ein eigener kleiner Player, der mit dem für Filme nichts teilt; darum belegt das Radio nie einen Zugang.
 * Den Ton bekommt es wie jede Musik vom System. Spiele fragen dort gar nicht nach und stören es darum nie, ein Anruf, eine andere App und der eigene Film nehmen ihn ihm weg.
 */
@OptIn(UnstableApi::class)
internal class ExoReceiver(private val context: Context, http: OkHttpClient, private val sign: (Sign) -> Unit) : Receiver {
    private var player: ExoPlayer? = null
    private var loud = 0f
    @Volatile private var hosts = emptySet<String>()

    /** Auch nach einer Weiterleitung kommt der Ton nur von den Rechnern, die beim Sender stehen. */
    private val net = http.newBuilder().dispatcher(Dispatcher()).readTimeout(10, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).addInterceptor { chain ->
        var ask = chain.request()
        repeat(4) {
            if (!at(ask.url.host, hosts)) { Log.i("MeinPlayer", "Radio: ${ask.url.host} steht nicht beim Sender"); throw IOException("Fremder Rechner") }
            val answer = chain.proceed(ask)
            val to = answer.header("Location")?.takeIf { answer.isRedirect }?.let(ask.url::resolve) ?: return@addInterceptor answer
            answer.close(); ask = ask.newBuilder().url(to).build()
        }
        throw IOException("Zu viele Weiterleitungen")
    }.build()

    /** Wann es wieder versucht wird, entscheidet allein das Radio. */
    private val once = object : DefaultLoadErrorHandlingPolicy() { override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo) = C.TIME_UNSET }

    override fun play(station: Station) {
        stop(); hosts = station.hosts
        player = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(net)).setLoadErrorHandlingPolicy(once))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 30_000, 1_500, 3_000).build())
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            // Am Fernseher heisst „Ton weg“ nicht, dass jemand den Kopfhörer gezogen hat.
            .setHandleAudioBecomingNoisy(!BuildConfig.TV)
            .build().also { p -> player = p; p.addListener(listener); p.volume = loud; p.setMediaItem(MediaItem.fromUri(station.url)); p.prepare(); p.play() }
    }

    override fun stop() { player?.let { player = null; it.removeListener(listener); it.release() } }
    override fun volume(to: Float) { loud = to; player?.volume = to }

    private val listener = object : Player.Listener {
        override fun onEvents(p: Player, events: Player.Events) {
            if (p !== player) return
            when {
                p.playerError != null || p.playbackState == Player.STATE_ENDED -> { p.playerError?.let { e -> Log.i("MeinPlayer", "Radio: " + generateSequence<Throwable>(e) { it.cause }.take(4).joinToString(" < ") { it.javaClass.simpleName }) }; sign(Sign.BROKEN) }
                !p.playWhenReady || p.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE -> sign(Sign.TAKEN)
                p.isPlaying -> sign(Sign.SOUND)
                p.playbackState == Player.STATE_BUFFERING -> sign(Sign.WAITING)
            }
        }
    }
}
