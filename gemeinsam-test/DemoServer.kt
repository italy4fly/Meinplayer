package app.meinplayer

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import java.util.Base64

/** Ein erfundener Xtream-Anbieter mit gemischtsprachigem Angebot. */
class DemoServer {
    val http = MockWebServer()
    val requests = java.util.concurrent.CopyOnWriteArrayList<String>()
    var maxConnections = 1
    /** Weitere Zugänge neben "anna": Benutzername und Passwort. */
    val others = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** So viele Streams laufen gerade anderswo über diesen Zugang. */
    val active = java.util.concurrent.ConcurrentHashMap<String, Int>()
    /** Zeigt der Anbieter belegte Zugänge auch in den Zahlen? Manche hinken nach. */
    @Volatile var countsLag = false
    /** Diese Zugänge sind abgelaufen. */
    val expired: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** Tage bis zum Ablauf, sonst 90. */
    val days = java.util.concurrent.ConcurrentHashMap<String, Int>()
    /** Ein ganz anderer Anbieter: andere Sender hinter denselben Nummern. */
    @Volatile var foreign = false
    val streams = java.util.concurrent.CopyOnWriteArrayList<String>()
    @Volatile var epgDown = false
    /** So viele weitere Filme im Drama, für lange Listen. */
    /** Zu welchen Sendern das Programm geholt wurde. */
    val guides = java.util.concurrent.CopyOnWriteArrayList<String>()
    @Volatile var moreMovies = 0
    /** Hundert bekannte Filme mit Genres dazu, für die Suche. */
    @Volatile var rich = false
    /** Der Anbieter nennt zu keinem davon ein Genre, weder in der Liste noch durch die Kategorie. */
    @Volatile var genreless = false
    /** Die Serien haben eine traurige Beschreibung, die Filme in der Liste wie immer keine. */
    @Volatile var sad = false
    /** Ein Anbieter nur mit Filmen und Serien. */
    @Volatile var noChannels = false
    /** Womit der Anbieter auf Videos antwortet. 404 heißt endgültig weg, bei 503 versucht es die App weiter. */
    @Volatile var videoCode = 404
    /** Liefert Filme und Folgen wirklich aus; null = wie [videoCode]. */
    @Volatile var film: ((RecordedRequest) -> MockResponse)? = null
    /** So lang sind Filme und Folgen laut Anbieter, in Sekunden. */
    @Volatile var filmSecs = 5220
    @Volatile var episodeSecs = 3060
    /** Bitrate in kbit/s, wie sie nur manche Anbieter nennen. Der weitere Klassiker braucht das Dreifache. */
    @Volatile var rate: Int? = null
    /** Vergibt der Anbieter seine Nummern neu, rücken alle Filme um so viel weiter. */
    @Volatile var renumbered = 0
    /** Diese Filme hat der Anbieter aus dem Angebot genommen. */
    @Volatile var withdrawn = emptySet<String>()
    /** Die Leitung ist tot: Statt einer Antwort bricht die Verbindung ab. */
    @Volatile var cut = false
    /** Sender nehmen die Verbindung an und schicken dann nichts, wie nach einem Wechsel des Netzes. */
    @Volatile var mute = false
    /** Mit Covern: je Film und Serie ein Bild in eigenen Farben. */
    @Volatile var covers = false
    /** Breite Szenenbilder in den Details; gemalt von [widePainter]. */
    @Volatile var scenes = false
    var widePainter: (Int, Int) -> ByteArray = { _, _ -> ByteArray(0) }
    /** Solange zu, kommen keine Details zu Filmen und Serien. */
    @Volatile var details: java.util.concurrent.CountDownLatch? = null
    @Volatile var detailsDown = false
    /** Ein weiterer Klassiker mit der Nummer 60, etwa mit einem sehr langen Namen. */
    @Volatile var extraMovie: String? = null
    /** Beschreibung der Filme. */
    @Volatile var plot = "Zwei Blutsbrüder kämpfen im Wilden Westen um ihre Ehre, einen Schatz und gegen einen ziemlich gemeinen Schurken."
    /** Auch die Sender haben Bilder. */
    @Volatile var logos = false
    /** So lange dauert jede Sendung. */
    @Volatile var epgStep = 3600L
    /** Malt die Cover: Nummer, erste und zweite Farbe. */
    var painter: (Int, Int) -> ByteArray = { _, _ -> ByteArray(0) }
    var coverColors = listOf(0xFFE2662B to 0xFF1B6E8C, 0xFF134B7A to 0xFFBFD9E8, 0xFFC2203A to 0xFFF4D35E, 0xFFD9A21B to 0xFFB3122A, 0xFF4F7F4A to 0xFFD8D2B0, 0xFF6E6E6E to 0xFFBDBDBD)
    private fun cover(id: Int) = coverColors[id % coverColors.size].let { (a, b) -> okio.Buffer().write(painter(a.toInt(), b.toInt())) }
    /** Bringt der Anbieter neue Filme, verschwinden die alten. */
    @Volatile var movieEdition = 0
    /** Der Anbieter antwortet, weiß aber zu keinem Sender etwas. */
    @Volatile var epgEmpty = false
    /** Was die unabhängige Programmquelle zeigt, der Reihe nach je eine Stunde, und wie viele Sekunden später als üblich. */
    @Volatile var guideTitles = listOf("Der Bergdoktor", "Quiz am Abend", "Spätnachrichten")
    @Volatile var guideDelay = 0L
    /** Solange gesetzt, lässt die Programmquelle auf sich warten. */
    @Volatile var guideHeld: java.util.concurrent.CountDownLatch? = null
    /** Die unabhängige Programmquelle: eine XMLTV-Datei. */
    val guide get() = http.url("/programm.xml").toString()

    private val now = System.currentTimeMillis() / 1000
    /** Für Bilder, die man herzeigt: erfundene Namen statt der wirklichen. */
    @Volatile var renames: List<Pair<String, String>> = emptyList()
    private fun renamed(s: String) = renames.fold(s) { t, (a, b) -> t.replace(a, b) }
    private fun b64(s: String) = Base64.getEncoder().encodeToString(renamed(s).toByteArray())

    private val channels = listOf("Das Erste", "ZDF", "RTL", "SAT.1", "ProSieben", "VOX", "kabel eins", "RTLZWEI", "3sat", "ARTE", "Tele 5", "DMAX", "ServusTV", "ORF 1", "SRF 1", "KiKA", "Super RTL")
    private val movies = listOf("Der Schuh des Manitu (2001)", "Das Boot (1981)", "Good Bye, Lenin! (2003)", "Lola rennt (1998)", "Das Leben der Anderen (2006)", "Im Westen nichts Neues (2022)", "Metropolis (1927)", "Nosferatu (1922)", "Victoria (2015)", "Toni Erdmann (2016)", "Systemsprenger (2019)", "Der Untergang (2004)")
    private val series = listOf("Dark", "Babylon Berlin", "Tatortreiniger", "Stromberg", "Der Pass", "4 Blocks")

    init {
        http.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.url.queryParameter("action") == "get_short_epg") guides += request.url.queryParameter("stream_id").orEmpty()
                requests += request.url.encodedPath + "?" + (request.url.queryParameter("action") ?: "")
                if (request.url.encodedPath == "/programm.xml") return MockResponse(body = xmltv())
                Regex("/cover/(\\d+)").find(request.url.encodedPath)?.let { return MockResponse.Builder().addHeader("Content-Type", "image/png").body(cover(it.groupValues[1].toInt())).build() }
                Regex("/szene/(\\d+)").find(request.url.encodedPath)?.let { m -> return MockResponse.Builder().addHeader("Content-Type", "image/png").body(coverColors[m.groupValues[1].toInt() % coverColors.size].let { (a, b) -> okio.Buffer().write(widePainter(a.toInt(), b.toInt())) }).build() }
                if (!request.url.encodedPath.endsWith("player_api.php")) {
                    val who = request.url.pathSegments.getOrNull(1).orEmpty()
                    streams += who
                    if (cut) return MockResponse.Builder().onResponseStart(mockwebserver3.SocketEffect.CloseSocket()).build()
                    if (mute && request.url.encodedPath.startsWith("/live/")) return MockResponse.Builder().onResponseStart(mockwebserver3.SocketEffect.Stall).build()
                    film?.takeIf { (active[who] ?: 0) < maxConnections && !request.url.encodedPath.startsWith("/live/") }?.let { return it(request) }
                    return MockResponse(code = if ((active[who] ?: 0) >= maxConnections) 403 else videoCode)
                }
                if (request.url.queryParameter("password") != (others[request.url.queryParameter("username")] ?: "geheim")) return MockResponse(body = """{"user_info":{"auth":0}}""")
                if (epgDown && request.url.queryParameter("action") == "get_short_epg") return MockResponse(code = 500)
                if (epgEmpty && request.url.queryParameter("action") in setOf("get_short_epg", "get_simple_data_table")) return MockResponse(body = """{"epg_listings":[]}""")
                if (request.url.queryParameter("action") in setOf("get_vod_info", "get_series_info")) { details?.await(30, java.util.concurrent.TimeUnit.SECONDS); if (detailsDown) return MockResponse(code = 500) }
                return MockResponse(body = renamed(answer(request)))
            }
        }
        http.start()
    }

    private val titles = listOf("Sportschau", "Wetter", "Tagesschau", "Tatort: Borowski und das Meer", "Tagesthemen", "Maischberger")
    /** Jede Stunde eine Sendung; gerade läuft immer der Tatort. */
    fun titleAt(secs: Long) = titles[(Math.floorDiv(secs - now + 1500, 3600L) + 3).mod(titles.size)]

    val address get() = http.url("/").toString()

    private fun xmltv(): String {
        guideHeld?.await(30, java.util.concurrent.TimeUnit.SECONDS)
        val time = java.text.SimpleDateFormat("yyyyMMddHHmmss Z", java.util.Locale.ROOT)
        val shows = guideTitles
        return channels.filter { it != "VOX" }.joinToString("", "<?xml version=\"1.0\"?><!DOCTYPE tv SYSTEM \"xmltv.dtd\"><tv>", "</tv>") { """<channel id="$it"><display-name>$it HD</display-name></channel>""" }
            .replace("</tv>", channels.joinToString("") { c ->
                (-2..40).joinToString("") { i ->
                    val start = now - 1500 + i * 3600L + guideDelay
                    """<programme start="${time.format(start * 1000)}" stop="${time.format((start + 3600) * 1000)}" channel="$c"><title>${shows[Math.floorMod(i, shows.size)]}</title><desc>Martin Gruber muss auf dem Berg eine schwere Entscheidung treffen.</desc></programme>"""
                }
            } + "</tv>")
    }

    private fun answer(r: RecordedRequest): String = when (r.url.queryParameter("action")) {
        null -> r.url.queryParameter("username").orEmpty().let { u -> """{"user_info":{"auth":1,"status":"${if (u in expired) "Expired" else "Active"}","exp_date":"${now + (days[u] ?: 90) * 86400L + 60}","max_connections":"$maxConnections","active_cons":"${if (countsLag) 0 else active[u] ?: 0}","allowed_output_formats":["m3u8","ts"]},"server_info":{"timezone":"Europe/Berlin"}}""" }
        "get_live_categories" -> cats("1" to "DE | VOLLPROGRAMM", "2" to "DE | DOKU & KULTUR", "3" to "AT | ÖSTERREICH", "4" to "CH | SCHWEIZ", "5" to "UK | SPORTS", "6" to "TR | ULUSAL", "7" to "DE | XXX", "8" to "PPV EVENTS")
        "get_live_streams" -> if (noChannels) "[]" else channels.flatMapIndexed { i, n ->
            val cat = when { n.startsWith("ORF") -> 3; n.startsWith("SRF") -> 4; n in setOf("3sat", "ARTE", "DMAX") -> 2; else -> 1 }
            listOf("HD", "FHD", "UHD HEVC").take(if (i < 6) 3 else 1).mapIndexed { q, tag ->
                """{"num":${i + 1},"name":"DE: ${if (foreign) "Anders " else ""}$n $tag","stream_id":${i * 10 + q + 1},"stream_icon":"${if (logos) http.url("/cover/$i") else ""}","category_id":"$cat","tv_archive":${if (i < 3 && q == 0) 1 else 0},"tv_archive_duration":"3"}"""
            }
        }.plus(listOf("""{"num":90,"name":"UK: BBC One","stream_id":901,"category_id":"5"}""", """{"num":91,"name":"TR: TRT 1","stream_id":902,"category_id":"6"}""", """{"num":92,"name":"DE: Nachtprogramm","stream_id":903,"category_id":"7"}"""))
            .joinToString(",", "[", "]")
        "get_vod_categories" -> cats(*(if (rich) arrayOf("24" to "DE | KOMÖDIEN", "25" to "DE | KRIMI & HORROR", "26" to "DE | ACTION & ABENTEUER", "27" to "DE | DOKUMENTATIONEN") else emptyArray()), "20" to "DE | KLASSIKER", "21" to "DE | DRAMA", "23" to "DE | KINDERFILME", "22" to "FR | FILMS DE NOEL")
        "get_vod_streams" -> movies.withIndex().filter { it.value !in withdrawn }.map { (i, n) -> """{"name":"DE - $n","stream_id":${i + 1 + renumbered},"stream_icon":"${if (covers) http.url("/cover/$i") else ""}","rating":"${7 + i % 3}.${i % 10}","added":"${1_700_000_000 - i}","category_id":"${20 + i % 2}","container_extension":"mkv"}""" }
            .plus(listOf("Der Räuber Hotzenplotz (2022)", "Die Biene Maja (2014)", "Das Sams (2001)", "Krieg der Knöpfe (2011)").mapIndexed { i, n -> """{"name":"DE - $n","stream_id":${50 + i},"rating":"7.5","added":"${1_600_000_000 - i}","category_id":"23","container_extension":"mp4"}""" })
            .plus(List(moreMovies) { i -> """{"name":"DE - Heimatfilm ${movieEdition * 1000 + i}","stream_id":${1000 + movieEdition * 1000 + i},"added":"${1_650_000_000 - i}","category_id":"21","container_extension":"mkv"}""" })
            .plus(if (!rich) emptyList() else MANY_FILMS.mapIndexed { i, (n, y, c, g, stars) -> """{"name":"DE - $n ${if (i % 9 == 0) "4K " else ""}($y)","stream_id":${2000 + i},"stream_icon":"${if (covers) http.url("/cover/${i + 3}") else ""}","rating":"$stars",${if (genreless) "" else "\"genre\":\"$g\","}"added":"${if (y >= "2022") now - i * 3_600 else 1_640_000_000L - i}","category_id":"${if (genreless) "20" else c}","container_extension":"mkv"}""" })
            .plus(listOfNotNull(extraMovie).map { """{"name":"DE - $it","stream_id":60,"added":"1500000000","category_id":"20","container_extension":"mkv"}""" })
            .plus("""{"name":"Le Père Noël","stream_id":99,"category_id":"22"}""").joinToString(",", "[", "]")
        "get_series_categories" -> cats("30" to "DE | SERIEN", "31" to "EN | SERIES")
        "get_series" -> series.mapIndexed { i, n -> """{"name":"DE - $n","series_id":${i + 1},"cover":"${if (covers) http.url("/cover/${i + 2}") else ""}","rating":"8.${i}","last_modified":"${1_700_000_000 - i}","category_id":"30",${if (sad) "\"plot\":\"Nach dem Tod der Mutter muss die Familie Abschied nehmen.\"," else ""}"genre":"Drama"}""" }.joinToString(",", "[", "]")
        "get_vod_info" -> """{"info":{"plot":"$plot","genre":"${if (r.url.queryParameter("vod_id") == "51") "Psychothriller" else "Komödie, Western"}","cast":"Michael Herbig, Christian Tramitz, Sky du Mont","director":"Michael Herbig","duration_secs":$filmSecs${rate?.let { ",\"bitrate\":${if (r.url.queryParameter("vod_id") == "60") it * 3 else it}" }.orEmpty()}${scene(r.url.queryParameter("vod_id"))}},"movie_data":{"container_extension":"mkv"}}"""
        "get_series_info" -> """{"info":{"plot":"Ein verschwundenes Kind bringt die Geheimnisse von vier Familien ans Licht."${scene(r.url.queryParameter("series_id"))}},"episodes":{${(1..if (r.url.queryParameter("series_id") == "6") 14 else 2).joinToString(",") { s ->
            "\"$s\":[" + (1..4).joinToString(",") { e -> """{"id":"${s * 100 + e}","episode_num":$e,"season":$s,"title":"Dark - S0${s}E0$e - ${listOf("Geheimnisse", "Lügen", "Gestern und heute", "Doppelleben")[e - 1]}","container_extension":"mkv","info":{"duration_secs":$episodeSecs${rate?.let { ",\"bitrate\":$it" }.orEmpty()},"plot":"Winden, 2019. Ein Junge verschwindet."}}""" } + "]"
        }}}}"""
        "get_short_epg", "get_simple_data_table" -> {
            val short = r.url.queryParameter("limit")?.toInt()
            (if (short != null) 0 until minOf(short, 31) else -3..30).joinToString(",", "{\"epg_listings\":[", "]}") { i ->
                val start = now - 1500 + i * epgStep
                """{"title":"${b64(titleAt(start))}","description":"${b64("Nachrichten des Tages, moderiert aus dem Studio in Hamburg." + if ((r.url.queryParameter("stream_id")?.toIntOrNull() ?: 99) < 10) " Danach der Kommissar: Ein Toter am Strand, ein verschwundener Fischer und ein Dorf, in dem niemand etwas gesehen haben will. Borowski fährt hinaus ans Meer und stößt auf eine alte Feindschaft zwischen zwei Fischern." else "")}","start":"2026-01-31 20:00:00","start_timestamp":"$start","stop_timestamp":"${start + epgStep}"}"""
            }
        }
        else -> "[]"
    }

    private fun scene(id: String?) = if (scenes) ""","backdrop_path":["${http.url("/szene/$id")}"]""" else ""
    private fun cats(vararg c: Pair<String, String>) = c.joinToString(",", "[", "]") { (id, n) -> """{"category_id":"$id","category_name":"$n"}""" }
}
