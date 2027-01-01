package app.meinplayer.playback

import app.meinplayer.core.Episode
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.LiveVariant
import app.meinplayer.core.Movie
import app.meinplayer.core.Program
import app.meinplayer.core.Quality
import app.meinplayer.core.Series
import app.meinplayer.core.XtreamApi
import app.meinplayer.data.CastMode
import app.meinplayer.data.Keys

/** So heisst eine Folge überall, wo Platz ist. In Staffel 0 führen Anbieter die Extras. */
fun episodeName(season: Int?, number: Int) = when (season) { null -> "Folge $number"; 0 -> "Extra $number"; else -> "Staffel $season, Folge $number" }
/** Nur unter Plakaten und im Auto. Vorgelesen wird trotzdem [episodeName]. */
fun episodeShort(season: Int?, number: Int) = if (season == null || season == 0) episodeName(season, number) else "S$season F$number"

/** Etwas, das man abspielen kann – unabhängig davon, ob auf dem Handy oder dem Fernseher. */
sealed interface Playable {
    val key: String
    val title: String
    val subtitle: String?
    val art: String?
    val isLive: Boolean get() = false

    /** @param siblings Liste, durch die mit Vor/Zurück gezappt wird. */
    data class Live(val channel: LiveChannel, val variant: LiveVariant, val siblings: List<LiveChannel>) : Playable {
        override val key get() = Keys.live(channel.key)
        override val title get() = channel.name
        override val subtitle get() = null
        override val art get() = channel.logo
        override val isLive get() = true
    }

    data class CatchUp(val channel: LiveChannel, val program: Program) : Playable {
        override val key get() = "catchup:${channel.key}:${program.start}"
        override val title get() = program.title
        override val subtitle get() = channel.name
        override val art get() = channel.logo
    }

    data class Film(val movie: Movie) : Playable {
        override val key get() = Keys.movie(movie.id)
        override val title get() = movie.name
        override val subtitle get() = movie.year?.toString()
        override val art get() = movie.poster
    }

    data class Show(val series: Series, val episode: Episode, val episodes: List<Episode>) : Playable {
        override val key get() = Keys.episode(episode.id)
        override val title get() = series.name
        override val subtitle get() = "${episodeName(episode.season, episode.number)} · ${episode.title}"
        override val art get() = series.poster
        val next: Episode? get() = episodes.getOrNull(episodes.indexOfFirst { it.id == episode.id } + 1)
        val previous: Episode? get() = episodes.getOrNull(episodes.indexOfFirst { it.id == episode.id } - 1)
    }

    /** Läuft schon auf dem Fernseher (z. B. nach App-Neustart), ist hier aber nicht mehr zuzuordnen. */
    data class External(
        override val title: String, override val art: String?, override val isLive: Boolean,
        /** Gehört einem anderen Profil: nur sagen, dass etwas läuft, nicht was. */
        val private: Boolean = false,
    ) : Playable {
        override val key get() = "external"
        override val subtitle get() = null
    }
}

enum class Route { DIRECT, RELAY, SEGMENT }

data class LocalSource(val url: String, val streamId: Int? = null)
data class CastSource(val url: String, val mime: String, val route: Route, val streamId: Int? = null)

object Sources {
    private const val HLS = "application/x-mpegURL"

    /**
     * Auf dem Handy: gute Qualität, aber nicht ungefragt 4K oder HEVC (Datenvolumen, Akku, ältere Geräte).
     * @param big nur am Fernseher: das Beste, was die Box abspielt; true = auch 4K
     */
    fun defaultVariant(channel: LiveChannel, preferredId: Int?, big: Boolean? = null): LiveVariant =
        channel.variants.firstOrNull { it.streamId == preferredId }
            ?: big?.let { uhd -> channel.variants.firstOrNull { uhd || it.quality != Quality.UHD } }
            ?: channel.variants.firstOrNull { it.quality != Quality.UHD && !it.hevc }
            ?: channel.variants.firstOrNull { it.quality != Quality.UHD }
            ?: channel.variants.first()

    /** @param big wie bei [defaultVariant] */
    fun local(item: Playable, api: XtreamApi, formats: Set<String>, big: Boolean? = null): List<LocalSource> = when (item) {
        is Playable.Live -> {
            // Ausweichen auf das, was am ehesten läuft: nicht ungefragt 4K oder HEVC, dann so nah wie möglich an der gewählten Qualität.
            val rank = item.variant.quality.rank
            val order = listOf(item.variant) + (item.channel.variants - item.variant).sortedWith(
                compareBy({ it.quality == Quality.UHD && big != true }, { it.hevc && big == null }, { it.quality.rank > rank }, { kotlin.math.abs(it.quality.rank - rank) }),
            )
            order.take(4).flatMap { v ->
                // .ts startet beim Zappen am schnellsten; HLS ist die Reserve.
                liveFormats(formats).map { LocalSource(api.liveUrl(v.streamId, it), v.streamId) }
            }
        }
        is Playable.CatchUp -> item.channel.archive?.let { v ->
            listOf("ts", "m3u8").mapNotNull { f -> api.catchupUrl(v.streamId, item.program, f)?.let { LocalSource(it) } }
        }.orEmpty()
        is Playable.Film -> listOf(LocalSource(api.movieUrl(item.movie.id, item.movie.extension)))
        is Playable.Show -> listOf(LocalSource(api.episodeUrl(item.episode.id, item.episode.extension)))
        is Playable.External -> emptyList()
    }

    private fun liveFormats(formats: Set<String>) =
        listOf("ts", "m3u8").filter { formats.isEmpty() || it in formats }.ifEmpty { listOf("ts", "m3u8") }

    /**
     * Mögliche Wege zum Chromecast, vielversprechendster zuerst.
     * @param worked Weg, der auf diesem Gerät zuletzt funktioniert hat – spart beim Zappen Fehlversuche.
     */
    fun cast(item: Playable, api: XtreamApi, formats: Set<String>, mode: CastMode, worked: Route?): List<CastSource> {
        val all = when (item) {
            is Playable.Live -> {
                // HEVC und 4K spielen nur neuere Chromecasts; gewählte Qualität zuerst, dann die verträglichste.
                val safe = item.channel.variants.sortedWith(compareBy({ it.hevc }, { it.quality == Quality.UHD }, { -it.quality.rank }))
                (listOf(item.variant) + safe).distinct().take(2).flatMap { v ->
                    val hls = api.liveUrl(v.streamId, "m3u8")
                    buildList {
                        if (formats.isEmpty() || "m3u8" in formats) {
                            add(CastSource(hls, HLS, Route.DIRECT, v.streamId))
                            add(CastSource(hls, HLS, Route.RELAY, v.streamId))
                        }
                        add(CastSource(api.liveUrl(v.streamId, "ts"), HLS, Route.SEGMENT, v.streamId))
                    }
                }
            }
            is Playable.CatchUp -> item.channel.archive?.let { v ->
                api.catchupUrl(v.streamId, item.program, "m3u8")?.let { both(it, HLS) }
            }.orEmpty()
            is Playable.Film -> file(api.movieUrl(item.movie.id, item.movie.extension), item.movie.extension)
            is Playable.Show -> file(api.episodeUrl(item.episode.id, item.episode.extension), item.episode.extension)
            is Playable.External -> emptyList()
        }
        val allowed = when (mode) {
            CastMode.AUTO -> all
            CastMode.DIRECT -> all.filter { it.route == Route.DIRECT }
            CastMode.PHONE -> all.filter { it.route != Route.DIRECT }
        }
        // sortedBy ist stabil: innerhalb der Gruppen bleibt die Reihenfolge erhalten.
        return if (worked == null) allowed else allowed.sortedBy { if (it.route == worked) 0 else 1 }
    }

    private fun both(url: String, mime: String) = listOf(CastSource(url, mime, Route.DIRECT), CastSource(url, mime, Route.RELAY))

    private fun file(url: String, extension: String): List<CastSource> = both(
        url,
        when (extension.lowercase()) {
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "m3u8" -> HLS
            else -> "video/mp4"
        },
    )
}
