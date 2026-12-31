package app.meinplayer.draht

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Was über den Draht geht. Nie dabei: eine Adresse, ein Zugang, ein Pfad, eine Nummer des Anbieters, die mehr verrät als „Film 55“.
 * Alle Angaben haben einen Vorgabewert, und Unbekanntes wird überlesen: So verstehen sich auch verschieden alte Fassungen.
 * In Listen stehen darum keine Aufzählungen, denn dort gäbe es für einen unbekannten Wert keinen Ersatz.
 */
object Draht {
    /** Steigt, sobald ein Aufruf dazukommt oder etwas anders gemeint ist. Neue Angaben allein brauchen das nicht. */
    const val PROTOCOL = 1
    /** Die älteste Fassung des Gegenübers, mit der diese hier noch zurechtkommt. */
    const val OLDEST = 1

    const val HOST = "app.meinplayer"
    const val SERVICE = "app.meinplayer.car.CarService"
    const val CAR = "app.meinplayer.auto"
    const val PERMISSION = "app.meinplayer.permission.AUTO"

    /** So oft meldet sich die Auto-App, auch in der Pause. */
    const val REPORT_MS = 5_000L
    /** Kommt so lange nichts, ist für die Haupt-App Schluss. */
    const val SILENCE_MS = 20_000L
    /** So lange hält eine Pause die Verbindung. Danach schliesst die Auto-App den Player und ruft [Host.stop]; weiter geht es mit [Host.start]. */
    const val PAUSE_MS = 60_000L

    /** So viele stehen höchstens in einer Reihe, auf einer Seite Sender und auf einer Seite Folgen. */
    const val ROW = 20
    const val CHANNELS = 60
    const val EPISODES = 200
    /** Android lässt je App rund ein Megabyte gleichzeitig durch, und jeder Buchstabe braucht zwei Byte. */
    const val LIMIT = 150_000

    /** Diese Adresse öffnet die Auto-App; sie gilt nur dort und führt nirgends hin. Dieselbe Form steht in den Playlists, die die Haupt-App umgeschrieben hat. */
    fun address(ticket: String, part: Int) = "draht://$ticket/$part"
    fun partOf(address: String): Pair<String, Int>? = ADDRESS.matchEntire(address)?.let { m -> m.groupValues[2].toIntOrNull()?.let { m.groupValues[1] to it } }
    private val ADDRESS = Regex("draht://([0-9a-f]{32})/([0-9]{1,9})")

    val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    inline fun <reified T> encode(value: T): String = json.encodeToString(value).also { check(it.length <= LIMIT) { "Zu viel für den Draht" } }
    inline fun <reified T> decode(text: String): T = json.decodeFromString(text)
}

@Serializable
data class Hello(val protocol: Int = 0, val oldest: Int = 0) {
    enum class Fit { YES, HOST_TOO_OLD, CAR_TOO_OLD }
    /** Aus Sicht der Auto-App. */
    fun fit(own: Int = Draht.PROTOCOL, least: Int = Draht.OLDEST) = if (protocol < least) Fit.HOST_TOO_OLD else if (own < oldest) Fit.CAR_TOO_OLD else Fit.YES
}

enum class Phase { LOADING, LOGGED_OUT, READY }

/** @param color wie der Kreis des Profils in der Haupt-App */
@Serializable
data class Who(val id: String = "", val name: String = "", val child: Boolean = false, val color: Int = 0)

/**
 * Die Startseite.
 * @param text nur, wenn nicht [Phase.READY]: was los ist, fertig zum Anzeigen
 * @param online falsch: Dann geht nur, was [Item.phone] hat
 * @param resume Weiterschauen, das Neuste zuerst, Serien und Filme gemischt
 * @param series ob es hinter dem Knopf etwas gibt; sonst fehlt er. Ebenso [movies], [live] und [phone] („Auf dem Handy“)
 * @param children in diese Kinderprofile lässt sich hier wechseln; leer im Kinderprofil
 * @param stuck warum der Wechsel gerade nicht geht, fertig zum Anzeigen
 */
@Serializable
data class Home(
    val phase: Phase = Phase.LOADING, val text: String? = null, val who: Who = Who(), val online: Boolean = true, val resume: List<Item> = emptyList(),
    val series: Boolean = false, val movies: Boolean = false, val live: Boolean = false, val phone: Boolean = false,
    val children: List<Who> = emptyList(), val stuck: String? = null,
)

/**
 * Ein Film oder eine Serie als Kachel.
 * @param key „movie:55“ oder „series:7“, genau so geht er an [Host.start] zurück
 * @param line kleine Zeile darunter, etwa „S2 F5 · noch 23 Min.“ oder das Jahr
 * @param fraction wie weit gesehen; null = nicht angefangen
 * @param picture ob sich [Host.picture] lohnt
 * @param phone liegt auf dem Handy; bei Serien: die Folge, die als Nächste käme
 */
@Serializable
data class Item(val key: String = "", val title: String = "", val line: String? = null, val fraction: Float? = null, val picture: Boolean = false, val phone: Boolean = false)

enum class Area { SERIES, MOVIES, PHONE }

@Serializable
data class Row(val title: String = "", val items: List<Item> = emptyList())

/** @param text warum es keine Reihen gibt */
@Serializable
data class Rows(val rows: List<Row> = emptyList(), val text: String? = null)

/** Die Seite eines Films. @param at wo es weiterginge, in Millisekunden; 0 = noch nicht angefangen  @param text warum er sich nicht zeigen lässt; dann gilt der Rest nicht */
@Serializable
data class Film(val item: Item = Item(), val line: String? = null, val plot: String? = null, val at: Long = 0, val text: String? = null)

/**
 * Eine Seite Folgen aus einer Staffel, höchstens [Draht.EPISODES].
 * @param seasons alle Staffeln, die es gibt
 * @param from der wievielte Eintrag der Staffel der erste hier ist  @param more danach kommen noch welche
 * @param next Schlüssel der Folge, bei der es weiterginge; sie muss nicht auf dieser Seite stehen
 * @param phone es sind nur die Folgen, die auf dem Handy liegen
 */
@Serializable
data class Episodes(
    val item: Item = Item(), val seasons: List<Int> = emptyList(), val season: Int = 0, val from: Int = 0, val more: Boolean = false,
    val episodes: List<Episode> = emptyList(), val next: String? = null, val text: String? = null, val phone: Boolean = false,
)

/** @param key „episode:99“  @param line „gesehen“, „noch 12 Min.“ oder die Dauer */
@Serializable
data class Episode(val key: String = "", val number: Int = 0, val title: String = "", val line: String? = null, val seen: Boolean = false, val fraction: Float? = null, val phone: Boolean = false)

/** @param id geht so an [Host.channels] zurück */
@Serializable
data class Group(val id: String = "", val title: String = "")

/**
 * Eine Seite Sender, höchstens [Draht.CHANNELS].
 * @param group die gezeigte Gruppe  @param text statt oder über der Liste, etwa „Für heute ist Sendeschluss.“
 */
@Serializable
data class Channels(val groups: List<Group> = emptyList(), val group: String = "", val from: Int = 0, val more: Boolean = false, val channels: List<Channel> = emptyList(), val text: String? = null)

/** @param key „live:zdf“ */
@Serializable
data class Channel(val key: String = "", val name: String = "", val picture: Boolean = false, val favorite: Boolean = false, val now: Show? = null, val next: Show? = null)

/** Eine Sendung. Zeiten in Epochensekunden. */
@Serializable
data class Show(val title: String = "", val start: Long = 0, val end: Long = 0)

/**
 * Was laufen soll.
 * @param key „series:7“ (dort, wo man war, sonst die erste Folge), „episode:99“, „movie:55“ oder „live:zdf“
 * @param series nur bei einer Folge: zu welcher Serie sie gehört
 * @param at Stelle in Millisekunden; null = wo es gemerkt ist, 0 = von vorn
 * @param anyway nur nach einem Nein mit [No.anyway] und nur nach einem eigenen Tipp darauf
 */
@Serializable
data class Wish(val key: String = "", val series: Int = 0, val at: Long? = null, val anyway: Boolean = false)

enum class Form {
    /** Eine Datei oder ein fortlaufender Strom, ein einziges Stück. */
    PLAIN,
    /** Eine Playlist; die Stücke darin tragen Adressen der Form [Draht.address]. */
    HLS,
}

/**
 * Es kann losgehen. Eine Verbindung zum Anbieter gibt es erst mit [Host.open].
 * @param ticket Zufallszahl; gilt, bis [Host.stop], ein neues [Host.start] oder ein Nein sie beendet
 * @param part damit beginnt der Player
 * @param at Stelle in Millisekunden; bei [live] immer 0
 * @param key was wirklich läuft, etwa die Folge hinter „series:7“; für einen neuen [Wish] an derselben Stelle  @param series dazu
 * @param after die nächste Folge für den Knopf am Ende; null, wenn es keine gibt. Gestartet wird sie nie von selbst.
 * @param notice kurz einzublenden, etwa „Weiter in SD“
 */
@Serializable
data class Play(
    val ticket: String = "", val part: Int = 0, val form: Form = Form.PLAIN, val live: Boolean = false, val at: Long = 0,
    val key: String = "", val series: Int = 0, val title: String = "", val line: String? = null, val phone: Boolean = false,
    val after: Episode? = null, val now: Show? = null, val next: Show? = null, val notice: String? = null,
)

/** Genau eines von beiden ist da. */
@Serializable
data class Start(val play: Play? = null, val no: No? = null)

enum class Why {
    OTHER,
    /** Die Haupt-App ist noch nicht so weit. */
    LOADING, LOGGED_OUT,
    /** Für dieses Profil nicht freigegeben, oder es gibt den Titel nicht; das wird nicht unterschieden. */
    NOT_ALLOWED,
    /** Für Kinder ist abends bei Sendern Schluss. */
    BEDTIME,
    /** Das Handy überträgt gerade auf einen Fernseher. */
    CASTING,
    /** Der eine Platz beim Anbieter ist besetzt. */
    BUSY,
    EXPIRED,
    /** Den Sender, Film oder Download gibt es nicht mehr. */
    GONE,
    NO_NET, SERVER, FORMAT,
    /** Dieses Ticket gilt nicht mehr, meist wegen eines neueren Starts. Kein Fehler: nichts anzeigen. */
    STOPPED,
    /** Am Handy läuft jetzt etwas. */
    PHONE,
    /** Das Profil hat gewechselt. */
    PROFILE,
}

/**
 * Es geht nicht (mehr).
 * @param text fertig zum Anzeigen
 * @param phone auf dem Handy liegt etwas, das stattdessen ginge
 * @param anyway „Trotzdem versuchen“ anbieten; nie im Kinderprofil
 * @param soon nur nach [Host.again]: Das Ticket gilt weiter. Text zeigen und [Host.again] gleich nochmals rufen; gewartet wird in der Haupt-App, und sie sagt auch, wann es genug ist.
 */
@Serializable
data class No(val why: Why = Why.OTHER, val text: String = "", val phone: Boolean = false, val anyway: Boolean = false, val soon: Boolean = false)

/** Woran es in der Auto-App hängt. */
enum class Hitch {
    /** Es kam nichts mehr, oder [Host.open] sagte Nein. */
    LOST,
    /** Der Player kann es nicht lesen oder nicht abspielen. */
    FORMAT,
    /** Ein Sender hörte einfach auf. */
    ENDED,
    /** Lädt seit [Draht.SILENCE_MS] ohne Fehler. */
    STUCK,
}

enum class State { PLAYING, PAUSED, LOADING }

/** Antwort auf eine Meldung. @param no gesetzt = sofort Schluss  @param now nur bei Sendern: was gerade läuft */
@Serializable
data class Go(val no: No? = null, val now: Show? = null, val next: Show? = null)
