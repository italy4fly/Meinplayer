package app.meinplayer.car

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.meinplayer.Graph
import app.meinplayer.core.Catalog
import app.meinplayer.core.GermanFilter
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Movie
import app.meinplayer.core.MovieDetails
import app.meinplayer.core.Program
import app.meinplayer.core.Series
import app.meinplayer.core.Title
import app.meinplayer.core.XtreamException
import app.meinplayer.data.Keys
import app.meinplayer.data.Library
import app.meinplayer.data.Profile
import app.meinplayer.data.SessionState
import app.meinplayer.data.Taste
import app.meinplayer.data.UserData
import app.meinplayer.downloads.Download
import app.meinplayer.downloads.Downloads
import app.meinplayer.draht.Area
import app.meinplayer.draht.Channel
import app.meinplayer.draht.Channels
import app.meinplayer.draht.Draht
import app.meinplayer.draht.Episode
import app.meinplayer.draht.Episodes
import app.meinplayer.draht.Film
import app.meinplayer.draht.Group
import app.meinplayer.draht.Home
import app.meinplayer.draht.Item
import app.meinplayer.draht.Phase
import app.meinplayer.draht.Row
import app.meinplayer.draht.Rows
import app.meinplayer.draht.Show
import app.meinplayer.draht.Who
import app.meinplayer.playback.Diary
import app.meinplayer.playback.KidsGate
import app.meinplayer.playback.Playable
import app.meinplayer.playback.episodeShort
import app.meinplayer.ui.Resume
import app.meinplayer.ui.Themes
import app.meinplayer.ui.minutes
import app.meinplayer.ui.nextUp
import app.meinplayer.ui.resumeList
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.LocalDate

/**
 * Was es im Auto zu sehen gibt: dasselbe wie am Handy, aus denselben Funktionen, ohne eine einzige Adresse.
 * Was erst ab 18 ist, fehlt hier auch bei Erwachsenen. Läuft auf den Fäden der Aufrufer.
 */
internal class Stock(private val graph: Graph, private val online: () -> Boolean) {
    private val repository = graph.repository
    private val user = graph.user

    /** Die Inhalte des aktiven Profils; null, solange es keine oder noch die eines anderen sind. */
    fun library(): Library? = repository.library.value?.takeIf { it.profileId == user.active.id }
    fun loaded(): List<Download> = graph.downloads?.list?.value.orEmpty().filter { it.state == Downloads.State.DONE && clean(it.item) }.map { it.item }

    fun clean(c: LiveChannel) = !c.adult && !GermanFilter.isAdult(c.name)
    fun clean(m: Movie) = !m.adult && !GermanFilter.isAdult(m.name)
    fun clean(s: Series) = !s.adult && !GermanFilter.isAdult(s.name)
    fun clean(d: Download) = !d.adult && !GermanFilter.isAdult(d.title)
    private fun clean(t: Title) = t.movie?.let(::clean) ?: clean(t.series!!)

    // ---- Startseite ----

    fun home(): Home {
        val active = user.active; val net = online(); val who = who(active)
        val session = repository.session.value
        if (session == SessionState.LoggedOut) return Home(Phase.LOGGED_OUT, Words.LOGGED_OUT, who, net)
        val done = loaded(); val library = library()
        if (session == SessionState.Starting || library == null && (net || done.isEmpty())) return Home(Phase.LOADING, if (net || session == SessionState.Starting) Words.LOADING else Words.NOTHING, who, net)
        val resume = library?.let { resumeList(it, user.data.value) }.orEmpty().filter { r -> r.movie?.let(::clean) ?: clean(r.series!!) }.map { item(it, done) }
        val children = if (active.child) emptyList() else user.family.value.children.map(::who)
        return Home(
            Phase.READY, if (net) null else if (done.isEmpty()) Words.NOTHING else Words.ONLY_PHONE, who, net, resume.filter { net || it.phone },
            series = net && library!!.series.any(::clean), movies = net && library!!.movies.any(::clean), live = net && library!!.channels.any(::clean), phone = done.isNotEmpty(),
            children = children, stuck = if (children.isNotEmpty() && graph.cast.device.value != null) Words.STUCK else null,
        )
    }

    private fun who(p: Profile) = Who(p.id, p.name.short(), p.child, p.color)

    // ---- Reihen ----

    @Volatile private var themes: Themes? = null

    suspend fun rows(area: Area): Rows {
        val done = loaded(); val data = user.data.value
        if (area == Area.PHONE) return Rows(listOf(Row("Serien", phone(done, true)), Row("Filme", phone(done, false))).filter { it.items.isNotEmpty() })
        val library = library() ?: return Rows(text = Words.LOADING)
        val series = area == Area.SERIES
        fun List<Title>.items() = asSequence().filter { (it.series != null) == series && clean(it) }.take(Draht.ROW).map { item(it, data, done) }.toList()
        val picks = Taste.picks(library, data).suggestions
        val day = LocalDate.now()
        val shelves = graph.finder?.let { f -> themes?.takeIf { it.fits(library, day.toEpochDay()) } ?: Themes(library, day.toEpochDay(), f.shelves(library, data, day)).also { themes = it } }
        val rows = listOf(
            Row("Weiterschauen", resumeList(library, data).filter { r -> if (series) r.series?.let(::clean) == true else r.movie?.let(::clean) == true }.map { item(it, done) }),
            Row("Meine Liste", data.favorites.mapNotNull { k -> val id = k.substringAfter(':').toIntOrNull(); if (k.startsWith("series:")) library.seriesById[id]?.let(::Title) else if (k.startsWith("movie:")) library.movieById[id]?.let(::Title) else null }.items()),
            Row("Auf dem Handy", phone(done, series)),
            Row(if (picks.personal) "Für dich" else "Zum Entdecken", picks.items.map { it.title }.items()),
            Row("Weil du „${picks.seed?.name?.short()}“ gesehen hast", if (picks.seed?.let(::clean) == true) picks.similar.map { it.title }.items() else emptyList()),
            if (series) Row("Neue Serien & Folgen", library.series.asSequence().filter(::clean).take(Draht.ROW).map { item(Title(it), data, done) }.toList())
            else Row("Neue Filme", library.movies.asSequence().filter(::clean).take(Draht.ROW).map { item(Title(it), data, done) }.toList()),
            // Eine halbe Reihe sieht nach Panne aus.
        ) + shelves?.rows(library, data).orEmpty().map { Row(it.title, it.titles.items()) }.filter { it.items.size >= 4 }
        return Rows(rows.filter { it.items.isNotEmpty() }.take(12))
    }

    fun close() { themes = null }

    private fun phone(done: List<Download>, series: Boolean): List<Item> = done.sortedByDescending { it.doneAt }.filter { (it.series != null) == series }
        .distinctBy { it.series?.id ?: it.movie!!.id }.take(Draht.ROW).map { d -> item(d.movie?.let(::Title) ?: Title(d.series!!), user.data.value, done) }

    private fun item(r: Resume, done: List<Download>): Item {
        val next = if (r.progress.finished) "Nächste Folge" else listOfNotNull(r.progress.episode?.let { episodeShort(r.progress.season, it) }, r.remaining).joinToString(" · ")
        return item(r.movie?.let(::Title) ?: Title(r.series!!), user.data.value, done).copy(line = next, fraction = r.progress.fraction.takeIf { !r.progress.finished })
    }

    private fun item(t: Title, data: UserData, done: List<Download>): Item {
        val own = done.filter { d -> if (t.movie != null) d.matches(Playable.Film(t.movie!!)) else d.series?.id == t.series!!.id }
        val next = if (t.series == null || own.isEmpty()) null else nextUp(known(t.series!!.id) ?: own.map { it.episode!! }, data.progress)
        return Item(
            t.key, t.name.short(), t.year?.toString(), data.progress[t.key]?.takeIf { !it.finished }?.fraction,
            picture = t.poster != null && online() || own.any { it.poster }, phone = if (t.movie != null) own.isNotEmpty() else next != null && own.any { it.episode!!.id == next.id },
        )
    }

    /** Alle Folgen, soweit ohne Anfrage bekannt. */
    private fun known(series: Int) = (repository.knownSeries(series)?.episodes ?: graph.downloads?.book?.value?.shows?.get(series))?.takeIf { it.isNotEmpty() }
    /**
     * Alle Folgen, notfalls vom Anbieter. Dazu das Genre, falls er eines nennt.
     * @param wanted welche davon gleich laufen soll: Liegt sie auf dem Handy, wird niemand gefragt
     */
    suspend fun episodesOf(series: Int, wanted: (List<app.meinplayer.core.Episode>) -> app.meinplayer.core.Episode? = { null }): Pair<List<app.meinplayer.core.Episode>, String?>? {
        val known = known(series); val own = loaded().filter { it.series?.id == series }
        // Nach der letzten bekannten könnte es beim Anbieter schon weitergehen.
        if (known != null) wanted(known)?.takeIf { e -> e != known.last() && own.any { it.episode?.id == e.id } }?.let { return known to null }
        val d = details(brief = known != null && own.isNotEmpty()) { repository.seriesDetails(series) }
        return (d ?: repository.knownSeries(series))?.takeIf { it.episodes.isNotEmpty() }?.let { it.episodes to it.genre } ?: known(series)?.let { it to null }
    }

    /** @param brief es ginge auch ohne: Dann nicht lange auf einen Anbieter warten, der nicht antwortet */
    private suspend fun <T : Any> details(brief: Boolean, ask: suspend () -> T?): T? = if (!online()) null else try { if (brief) withTimeoutOrNull(BRIEF) { ask() } else ask() } catch (_: XtreamException) { null }

    // ---- Seiten ----

    suspend fun movie(id: Int): Film {
        val d = loaded().firstOrNull { it.movie?.id == id }
        val m = library()?.movieById?.get(id)?.takeIf(::clean) ?: d?.movie ?: return Film(text = if (library() == null) Words.LOADING else Words.none(user.active.child))
        val info: MovieDetails? = details(brief = d != null) { repository.movieDetails(id) } ?: repository.knownMovie(id)
        if (d == null && !allowed(m.copy(genre = listOfNotNull(m.genre, info?.genre).joinToString(", ")))) return Film(text = Words.none(user.active.child))
        val genre = (info?.genre ?: m.genre ?: d?.genre)?.split(',', '/', '|')?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(2)?.joinToString(", ")?.ifEmpty { null }
        val secs = info?.durationSecs ?: d?.durationSecs
        return Film(
            item(Title(m), user.data.value, loaded()), listOfNotNull(m.year?.toString(), genre, secs?.takeIf { it >= 60 }?.let(::minutes)).joinToString(" · ").short().ifEmpty { null },
            (info?.plot ?: d?.plot)?.tidy(2_000), Diary(user).resumePosition(Playable.Film(m)),
        )
    }

    suspend fun episodes(id: Int, season: Int, from: Int, phone: Boolean): Episodes {
        val done = loaded().filter { it.series?.id == id }
        val s = library()?.seriesById?.get(id)?.takeIf(::clean) ?: done.firstOrNull()?.series ?: return Episodes(text = if (library() == null) Words.LOADING else Words.none(user.active.child))
        if (phone && done.isEmpty()) return Episodes(text = Words.FILE_GONE)
        val (all, genre) = if (phone) done.map { it.episode!! }.sortedWith(compareBy({ it.season }, { it.number })) to null else episodesOf(id) ?: return Episodes(text = if (online()) Words.SERVER else Words.NO_NET)
        if (done.isEmpty() && !allowed(s.copy(genre = listOfNotNull(s.genre, genre).joinToString(", ")))) return Episodes(text = Words.none(user.active.child))
        val progress = user.data.value.progress
        val next = nextUp(all, progress)
        val seasons = all.map { it.season }.distinct()
        val shown = if (season in seasons) season else next?.season ?: seasons.first()
        val own = all.filter { it.season == shown }
        val start = if (season in seasons) from.coerceIn(0, own.size) else own.indexOf(next).coerceAtLeast(0) / Draht.EPISODES * Draht.EPISODES
        return Episodes(
            item(Title(s), user.data.value, loaded()), seasons, shown, start, start + Draht.EPISODES < own.size,
            own.drop(start).take(Draht.EPISODES).map { episode(it, done) }, next?.let { Keys.episode(it.id) }, phone = phone,
        )
    }

    fun episode(e: app.meinplayer.core.Episode, done: List<Download> = loaded()): Episode {
        val p = user.data.value.progress[Keys.episode(e.id)]
        val line = if (p?.finished == true) "gesehen" else if (p != null && p.positionMs > 30_000) "noch ${minutes(((p.durationMs - p.positionMs) / 1000).toInt().coerceAtLeast(60))}" else e.durationSecs?.takeIf { it >= 60 }?.let(::minutes)
        return Episode(Keys.episode(e.id), e.number, e.title.short(), line, p?.finished == true, p?.takeIf { !it.finished }?.fraction, done.any { it.episode?.id == e.id })
    }

    private fun rules() = user.active.let { p -> if (p.child) KidsPolicy(p.access, repository.catalog.value ?: Catalog()) else null }
    private fun allowed(m: Movie) = rules()?.allows(m) != false
    private fun allowed(s: Series) = rules()?.allows(s) != false

    // ---- Sender ----

    suspend fun channels(group: String?, from: Int): Channels {
        val library = library() ?: return Channels(text = Words.LOADING)
        val p = user.active
        if (p.child && p.access.daytimeOnly && !KidsPolicy.daytime(System.currentTimeMillis() / 1000)) return Channels(text = KidsGate.BEDTIME)
        val data = user.data.value; val favorites = data.favorites.filter { it.startsWith("live:") }.map { it.removePrefix("live:") }
        val mine = (favorites + data.recentChannels).distinct().mapNotNull(library.channelByKey::get).filter(::clean)
        val groups = listOfNotNull(Group(MINE, "Meine Sender").takeIf { mine.isNotEmpty() }, Group(ALL, "Alle Sender")) +
            library.liveCategories.filter { c -> !c.adult && !GermanFilter.isAdult(c.name) }.take(200).map { Group(CATEGORY + it.id, it.name.short()) }
        val shown = groups.firstOrNull { it.id == group } ?: groups.first()
        val all = when (shown.id) { MINE -> mine; ALL -> library.channels.filter(::clean); else -> library.channels.filter { shown.id.removePrefix(CATEGORY) in it.categoryIds && clean(it) } }
        val start = from.coerceIn(0, all.size)
        val page = all.drop(start).take(Draht.CHANNELS).mapNotNull { c ->
            val on = known(c)
            // Der Start lehnte ihn gerade ab.
            if (on.barred) null else Channel(Keys.live(c.key), c.name.short(), c.logo != null && online(), c.key in favorites, on.now, on.next)
        }
        return Channels(groups, shown.id, start, start + Draht.CHANNELS < all.size, page, if (all.isEmpty()) "Hier ist gerade kein Sender." else null)
    }

    /** @param barred für dieses Kind läuft gerade etwas Unpassendes */
    class Air(val now: Show?, val next: Show?, val barred: Boolean)

    /** Nur was schon da ist: Eine ganze Liste soll den Anbieter keine einzige Anfrage kosten. */
    suspend fun known(c: LiveChannel): Air = air(repository.knownPrograms(c) ?: if (repository.hasGuide(c)) repository.programGuide.programs(c) else emptyList())

    fun air(programs: List<Program>): Air {
        val p = user.active; val secs = System.currentTimeMillis() / 1000
        val now = programs.firstOrNull { secs in it.start until it.end }
        val next = programs.firstOrNull { it.start > secs && it !== now }
        fun bad(q: Program) = GermanFilter.isAdult(q.title) || p.child && KidsPolicy.unsuitable(q.title)
        fun show(q: Program?) = q?.takeIf { !bad(it) }?.let { Show(it.title.short(), it.start, it.end) }
        return Air(show(now), show(next?.takeIf { !p.child || !p.access.daytimeOnly || KidsPolicy.daytime(it.start) }), p.child && now != null && bad(now))
    }

    // ---- Bilder ----

    private val slots = Semaphore(4)

    /** Klein und schon fertig gerechnet; null, wenn es keines gibt. */
    suspend fun picture(key: String, width: Int): ByteArray? {
        val library = library(); val name = key.substringAfter(':'); val id = name.toIntOrNull()
        val own = loaded().firstOrNull { d -> if (key.startsWith("movie:")) d.movie?.id == id else key.startsWith("series:") && d.series?.id == id && d.poster }?.let { graph.downloads?.poster(it) }
        val url = when (key.substringBefore(':')) {
            "movie" -> library?.movieById?.get(id)?.takeIf(::clean)?.poster
            "series" -> library?.seriesById?.get(id)?.takeIf(::clean)?.poster
            "live" -> library?.channelByKey?.get(name)?.takeIf(::clean)?.logo
            else -> null
        }
        return slots.withPermit {
            try {
                val raw = own?.takeIf { it.exists() }?.readBytes() ?: url?.toHttpUrlOrNull()?.takeIf { online() }?.let { load(it) } ?: return null
                shrink(raw, width.coerceIn(32, MOST), logo = key.startsWith("live:"))
            } catch (_: IOException) { null }
        }
    }

    private fun load(url: okhttp3.HttpUrl): ByteArray? = graph.imageHttp.newCall(Request.Builder().url(url).build()).execute().use { r ->
        if (!r.isSuccessful || r.body.source().request(MOST_BYTES + 1)) null else r.body.bytes()
    }

    private fun shrink(raw: ByteArray, width: Int, logo: Boolean): ByteArray? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(raw, 0, raw.size, it) }
        if (size.outWidth <= 0 || size.outHeight <= 0) return null
        var sample = 1
        while (size.outWidth / (sample * 2) >= width) sample *= 2
        val b = BitmapFactory.decodeByteArray(raw, 0, raw.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val small = if (b.width <= width) b else Bitmap.createScaledBitmap(b, width, (b.height.toLong() * width / b.width).toInt().coerceAtLeast(1), true)
        // Senderlogos sind oft durchsichtig.
        return ByteArrayOutputStream().also { small.compress(if (logo) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
    }

    companion object {
        const val MINE = "mine"; const val ALL = "all"; const val CATEGORY = "cat:"
        private const val MOST = 600
        private const val BRIEF = 2_500L
        private const val MOST_BYTES = 8L shl 20
        private val address = Regex("""\S*://\S*""")
        /** Auch in fremden Texten steht nie eine Adresse. */
        fun String.tidy(most: Int) = replace(address, "").trim().take(most)
        fun String.short() = tidy(160)
    }
}
