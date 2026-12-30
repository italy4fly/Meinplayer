package app.meinplayer.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.decodeToSequence
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedInputStream
import java.io.IOException
import java.util.Base64
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Fehler mit Text, der direkt angezeigt werden darf. Enthält bewusst nie URLs (darin steckt das Passwort). */
class XtreamException(val kind: Kind, message: String) : IOException(message) {
    enum class Kind { AUTH, EXPIRED, NETWORK, SERVER, FORMAT }
}

/** @param people auch die Besetzung aus der Serienliste behalten. Sie macht die Liste deutlich grösser, darum nur auf Wunsch. */
@OptIn(ExperimentalSerializationApi::class)
class XtreamApi(private val client: OkHttpClient, val credentials: Credentials, private val people: Boolean = false) {

    private val json = Json { isLenient = true; ignoreUnknownKeys = true; coerceInputValues = true }
    private val base: HttpUrl = credentials.server.toHttpUrlOrNull()
        ?: throw XtreamException(XtreamException.Kind.NETWORK, "Die Server-Adresse ist ungültig.")

    // ---- Konto ----

    suspend fun account(): Account {
        val root = request(null) { json.decodeFromStream<JsonElement>(it) } as? JsonObject
        val info = root?.obj("user_info")
            ?: throw XtreamException(XtreamException.Kind.FORMAT, "Der Server antwortet nicht wie ein Xtream-Server. Stimmt die Adresse?")
        if (info.int("auth") == 0) throw XtreamException(XtreamException.Kind.AUTH, "Benutzername oder Passwort ist falsch.")
        val status = info.str("status") ?: "Active"
        when (status.lowercase()) {
            "expired" -> throw XtreamException(XtreamException.Kind.EXPIRED, "Dein Abo ist abgelaufen.")
            "banned", "disabled" -> throw XtreamException(XtreamException.Kind.AUTH, "Dieses Konto wurde vom Anbieter gesperrt.")
        }
        return Account(
            status = status,
            expiresAt = info.long("exp_date")?.takeIf { it > 0 },
            activeConnections = info.int("active_cons"),
            maxConnections = info.int("max_connections")?.takeIf { it > 0 },
            isTrial = info.int("is_trial") == 1,
            formats = (info["allowed_output_formats"] as? JsonArray).orEmpty().mapNotNull { it.text() }.toSet(),
            timezone = root.obj("server_info")?.str("timezone"),
        )
    }

    // ---- Katalog ----

    suspend fun categories(type: ContentType): List<Category> {
        val action = when (type) {
            ContentType.LIVE -> "get_live_categories"
            ContentType.MOVIE -> "get_vod_categories"
            ContentType.SERIES -> "get_series_categories"
        }
        return list(action) { o ->
            val id = o.str("category_id") ?: return@list null
            val name = o.str("category_name") ?: return@list null
            Category(id, name, Names.cleanCategory(name), GermanFilter.classify(name), GermanFilter.isAdult(name))
        }.distinctBy { it.id }
    }

    suspend fun live(accept: (name: String, categoryIds: List<String>) -> Boolean): List<RawLive> =
        list("get_live_streams") { o ->
            val id = o.int("stream_id") ?: return@list null
            val name = o.str("name") ?: return@list null
            val cats = o.categoryIds()
            if (!accept(name, cats)) return@list null
            RawLive(
                streamId = id, name = name, logo = o.image("stream_icon"), number = o.int("num") ?: Int.MAX_VALUE, categoryIds = cats,
                archiveDays = if (o.int("tv_archive") == 1) (o.int("tv_archive_duration") ?: 1).coerceAtLeast(1) else 0,
                adult = o.int("is_adult") == 1 || GermanFilter.isAdult(name), epgId = o.str("epg_channel_id"),
            )
        }

    suspend fun movies(accept: (name: String, categoryIds: List<String>) -> Boolean): List<Movie> =
        list("get_vod_streams") { o ->
            val id = o.int("stream_id") ?: return@list null
            val raw = o.str("name") ?: o.str("title") ?: return@list null
            val cats = o.categoryIds()
            if (Names.isSeparator(raw) || !accept(raw, cats)) return@list null
            val (title, year) = Names.cleanTitle(raw)
            Movie(
                id = id, name = title, poster = o.image("stream_icon"), rating = o.rating(), year = year ?: o.year(),
                added = o.long("added") ?: 0, categoryIds = cats, extension = o.str("container_extension") ?: "mp4",
                adult = o.int("is_adult") == 1, genre = o.str("genre"), quality = Names.quality(raw),
            )
        }

    suspend fun series(accept: (name: String, categoryIds: List<String>) -> Boolean): List<Series> =
        list("get_series") { o ->
            val id = o.int("series_id") ?: return@list null
            val raw = o.str("name") ?: o.str("title") ?: return@list null
            val cats = o.categoryIds()
            if (Names.isSeparator(raw) || !accept(raw, cats)) return@list null
            val (title, year) = Names.cleanTitle(raw)
            Series(
                id = id, name = title, poster = o.image("cover"), rating = o.rating(), year = year ?: o.year(),
                modified = o.long("last_modified") ?: 0, categoryIds = cats, genre = o.str("genre"), plot = o.str("plot"),
                adult = o.int("is_adult") == 1, cast = if (people) o.str("cast") ?: o.str("actors") else null,
            )
        }

    // ---- Details ----

    suspend fun movieDetails(id: Int): MovieDetails {
        val root = request("get_vod_info", "vod_id" to id.toString()) { json.decodeFromStream<JsonElement>(it) } as? JsonObject
        val i = root?.obj("info") ?: JsonObject(emptyMap())
        return MovieDetails(
            plot = i.str("plot") ?: i.str("description"), genre = i.str("genre"), cast = i.str("cast") ?: i.str("actors"),
            director = i.str("director"), durationSecs = i.int("duration_secs")?.takeIf { it > 0 }, backdrop = i.backdrop(),
            rating = i.rating(), year = i.year(), extension = root?.obj("movie_data")?.str("container_extension"), bitrate = i.int("bitrate"),
        )
    }

    suspend fun seriesDetails(id: Int): SeriesDetails {
        val root = request("get_series_info", "series_id" to id.toString()) { json.decodeFromStream<JsonElement>(it) } as? JsonObject
        val i = root?.obj("info") ?: JsonObject(emptyMap())
        // Mal ein Objekt {"1": [...]}, mal eine Liste von Listen.
        val groups: List<Pair<Int?, JsonElement>> = when (val e = root?.get("episodes")) {
            is JsonObject -> e.map { (k, v) -> k.toIntOrNull() to v }
            is JsonArray -> e.map { null to it }
            else -> emptyList()
        }
        val episodes = groups.flatMap { (season, items) ->
            val list = when (items) {
                is JsonArray -> items
                is JsonObject -> if ("id" in items) JsonArray(listOf(items)) else JsonArray(items.values.toList())
                else -> JsonArray(emptyList())
            }
            list.filterIsInstance<JsonObject>().mapNotNull { o ->
                val eid = o.int("id") ?: return@mapNotNull null
                val info = o.obj("info")
                val number = o.int("episode_num") ?: 0
                Episode(
                    id = eid, season = o.int("season") ?: season ?: 1, number = number,
                    title = episodeTitle(o.str("title"), number), plot = info?.str("plot"), image = info?.image("movie_image"),
                    durationSecs = info?.int("duration_secs")?.takeIf { it > 0 }, extension = o.str("container_extension") ?: "mp4", bitrate = info?.int("bitrate"),
                )
            }
        }.distinctBy { it.id }.sortedWith(compareBy({ it.season }, { it.number }))
        return SeriesDetails(i.str("plot"), i.str("genre"), i.str("cast"), i.backdrop(), episodes)
    }

    /** Laufende und nächste Sendungen. */
    suspend fun shortEpg(streamId: Int, limit: Int = 4): List<Program> =
        epg("get_short_epg", "stream_id" to streamId.toString(), "limit" to limit.toString())

    /** Komplettes Programm inkl. Vergangenheit (für Catch-up). */
    suspend fun fullEpg(streamId: Int): List<Program> = epg("get_simple_data_table", "stream_id" to streamId.toString())

    private suspend fun epg(action: String, vararg params: Pair<String, String>): List<Program> {
        val root = request(action, *params) { json.decodeFromStream<JsonElement>(it) } as? JsonObject
        return (root?.get("epg_listings") as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { o ->
            val start = o.long("start_timestamp") ?: return@mapNotNull null
            val end = o.long("stop_timestamp") ?: return@mapNotNull null
            if (end <= start) return@mapNotNull null
            Program(
                title = decode(o.str("title")).ifBlank { "Keine Angabe" }, description = decode(o.str("description")),
                start = start, end = end, serverStart = o.str("start"), hasArchive = o.int("has_archive") == 1,
            )
        }.distinctBy { it.start }.sortedBy { it.start }
    }

    // ---- Stream-Adressen ----

    fun liveUrl(streamId: Int, format: String) = stream("live", "$streamId.$format")
    fun movieUrl(id: Int, extension: String) = stream("movie", "$id.$extension")
    fun episodeUrl(id: Int, extension: String) = stream("series", "$id.$extension")

    fun catchupUrl(streamId: Int, program: Program, format: String): String? {
        // "2026-01-31 20:15:00" → "2026-01-31:20-15"
        val m = Regex("""^(\d{4}-\d{2}-\d{2})[ T](\d{2}):(\d{2})""").find(program.serverStart ?: return null) ?: return null
        val (day, h, min) = m.destructured
        val minutes = ((program.end - program.start + 59) / 60).coerceAtLeast(1)
        return base.newBuilder().addPathSegment("timeshift").addPathSegment(credentials.username).addPathSegment(credentials.password)
            .addPathSegment(minutes.toString()).addPathSegment("$day:$h-$min").addPathSegment("$streamId.$format").build().toString()
    }

    private fun stream(kind: String, file: String) = base.newBuilder()
        .addPathSegment(kind).addPathSegment(credentials.username).addPathSegment(credentials.password).addPathSegment(file)
        .build().toString()

    // ---- Netzwerk ----

    /** Liest Listen Element für Element – Anbieter liefern gern 100.000 Einträge am Stück. */
    private suspend fun <T : Any> list(action: String, map: (JsonObject) -> T?): List<T> {
        val context = coroutineContext
        return request(action) { stream ->
            when (stream.firstChar()) {
                '[' -> json.decodeToSequence<JsonElement>(stream, DecodeSequenceMode.ARRAY_WRAPPED)
                    .onEach { context.ensureActive() }
                    .mapNotNull { (it as? JsonObject)?.let(map) }.toList()
                '{' -> {
                    val o = json.decodeFromStream<JsonElement>(stream) as JsonObject
                    // Überlastete Panels antworten mit dem Konto statt mit der Liste. Das ist kein leerer Katalog!
                    if ("user_info" in o) throw SerializationException("Konto statt Liste")
                    o.values.filterIsInstance<JsonObject>().mapNotNull(map)
                }
                null -> throw SerializationException("Leere Antwort")
                else -> throw SerializationException("Unerwartete Antwort")
            }
        }
    }

    private fun BufferedInputStream.firstChar(): Char? {
        while (true) {
            mark(1)
            val c = read()
            if (c < 0) return null
            // BOM und Leerraum überspringen
            if (c.toChar().isWhitespace() || c == 0xEF || c == 0xBB || c == 0xBF) continue
            reset()
            return c.toChar()
        }
    }

    private suspend fun <T> request(action: String?, vararg params: Pair<String, String>, read: (BufferedInputStream) -> T): T {
        val url = base.newBuilder().addPathSegment("player_api.php")
            .addQueryParameter("username", credentials.username).addQueryParameter("password", credentials.password)
            .apply { action?.let { addQueryParameter("action", it) }; params.forEach { (k, v) -> addQueryParameter(k, v) } }
            .build()
        val call = client.newCall(Request.Builder().url(url).build())
        try {
            // Alles im Hintergrund, auch das Schließen: Es liest Reste aus dem Netz, und dafür beendet Android die App auf dem Hauptthread.
            return withContext(Dispatchers.IO) { call.await().use { response ->
                when (response.code) {
                    in 200..299 -> Unit
                    401, 403 -> throw XtreamException(XtreamException.Kind.AUTH, "Der Server verweigert den Zugriff (${response.code}). Stimmen die Zugangsdaten?")
                    404 -> throw XtreamException(XtreamException.Kind.FORMAT, "Unter dieser Adresse läuft kein Xtream-Server (404).")
                    else -> throw XtreamException(XtreamException.Kind.SERVER, "Der Server hat gerade ein Problem (Fehler ${response.code}).")
                }
                runInterruptible { read(BufferedInputStream(response.body.byteStream(), 1 shl 16)) }
            } }
        } catch (e: XtreamException) {
            throw e
        } catch (_: SerializationException) {
            throw XtreamException(XtreamException.Kind.FORMAT, "Der Server hat eine unlesbare Antwort geschickt.")
        } catch (e: IOException) {
            coroutineContext.ensureActive()
            throw XtreamException(
                XtreamException.Kind.NETWORK,
                when (e) {
                    is java.net.UnknownHostException -> "Server nicht gefunden. Bist du online und stimmt die Adresse?"
                    is java.net.SocketTimeoutException -> "Der Server antwortet nicht (Zeitüberschreitung)."
                    else -> "Keine Verbindung zum Server."
                },
            )
        }
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) {
                cont.resume(response) { _, r, _ -> r.close() }
            }
        })
    }

    // ---- JSON-Helfer: Panels mischen Zahlen, Strings, null und leere Arrays ----

    private fun JsonElement.text(): String? =
        (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

    private fun JsonObject.str(key: String) = get(key)?.text()
    private fun JsonObject.long(key: String) = str(key)?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }
    private fun JsonObject.int(key: String) = when (str(key)) {
        "true" -> 1
        "false" -> 0
        else -> long(key)?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
    }
    private fun JsonObject.obj(key: String) = get(key) as? JsonObject
    private fun JsonObject.image(key: String) = str(key)?.takeIf { it.startsWith("http") }
    private fun JsonObject.rating() = str("rating")?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0 && it <= 10 }
    private fun JsonObject.year() = (str("year") ?: str("releasedate") ?: str("releaseDate") ?: str("release_date"))
        ?.let { Regex("""(19|20)\d{2}""").find(it)?.value?.toInt() }
    private fun JsonObject.backdrop() = when (val b = get("backdrop_path")) {
        is JsonArray -> b.firstNotNullOfOrNull { it.text() }
        is JsonPrimitive -> b.text()
        else -> null
    }?.takeIf { it.startsWith("http") } ?: image("cover_big") ?: image("movie_image")

    private fun JsonObject.categoryIds(): List<String> {
        val many = (get("category_ids") as? JsonArray).orEmpty().mapNotNull { it.text() }
        return (listOfNotNull(str("category_id")) + many).distinct()
    }

    private fun decode(base64: String?): String {
        if (base64 == null) return ""
        return try {
            String(Base64.getMimeDecoder().decode(base64), Charsets.UTF_8).trim()
                // Manche Panels liefern Klartext, der zufällig dekodierbar ist – dann entsteht Zeichensalat.
                .takeIf { '\uFFFD' !in it && it.none { c -> c.isISOControl() && !c.isWhitespace() } } ?: base64
        } catch (_: IllegalArgumentException) {
            base64
        }
    }

    /** "Serie - S01E03 - Der Anfang" → "Der Anfang" */
    private fun episodeTitle(raw: String?, number: Int): String {
        if (raw == null) return "Folge $number"
        val tail = Regex("""(?i)S\d{1,3}\s*E\d{1,4}\s*[-–:.]*\s*(.*)$""").find(raw)?.groupValues?.get(1)?.trim()
        return when {
            tail == null -> raw
            tail.isEmpty() -> "Folge $number"
            else -> tail
        }
    }
}
