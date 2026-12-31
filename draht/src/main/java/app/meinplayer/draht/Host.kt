package app.meinplayer.draht

import android.os.ParcelFileDescriptor
import java.io.IOException
import java.io.InputStream

/**
 * Alles, was MeinPlayer Auto von MeinPlayer will. Die Haupt-App entscheidet, die Auto-App zeigt und spielt.
 *
 * - Jeder Aufruf darf warten (aufs Netz, auf den Anbieter). Die Auto-App ruft darum nie auf dem Hauptfaden.
 * - Es gibt höchstens ein gültiges Ticket und höchstens eine Verbindung zum Anbieter. Ein neues [start] beendet das vorige, auch eines, das noch wartet: Jenes bekommt [Why.STOPPED].
 * - Endet etwas ohne Zutun der Auto-App, ruft die Haupt-App [Ear.ended]; die Antwort auf [report] sagt dasselbe, falls der Ruf verloren ging.
 */
interface Host {
    /** Zuerst. Passt [Hello.fit] nicht, folgt nichts weiter. */
    fun hello(protocol: Int, ear: Ear): Hello
    fun home(): Home
    fun rows(area: Area): Rows
    fun movie(id: Int): Film
    /** @param season -1 = wo es weiterginge; dann zählt auch [from] nicht  @param from ab dem wievielten Eintrag der Staffel  @param phone nur, was auf dem Handy liegt, und ohne beim Anbieter zu fragen */
    fun episodes(series: Int, season: Int = -1, from: Int = 0, phone: Boolean = false): Episodes
    /** @param group null = die erste, also „Meine Sender“, wenn es sie gibt */
    fun channels(group: String? = null, from: Int = 0): Channels
    /** Ein kleines Bild (JPEG oder PNG) zu einem Schlüssel aus den Listen. @param width so breit wird es höchstens gebraucht, in Pixeln  @return null, wenn es keines gibt */
    fun picture(key: String, width: Int): ParcelFileDescriptor?

    /** Nur nach einem Fingertipp. */
    fun start(wish: Wish): Start
    /** Der Player ist hängen geblieben. Die Haupt-App sucht den nächsten Weg: neu verbinden, andere Qualität, anderer Zugang. Sie weiss selbst, was der Anbieter gesagt hat. Das Ticket bleibt, [Play.part] ist neu. */
    fun again(ticket: String, at: Long, hitch: Hitch): Start
    /** Öffnet ein Stück ab einem Byte. Eine noch offene ältere Verbindung schliesst die Haupt-App vorher. @param length -1 = bis zum Ende */
    fun open(ticket: String, part: Int, position: Long, length: Long = -1): Source
    /** Alle [Draht.REPORT_MS], auch beim Laden und in der Pause; bei Sendern sind [at] und [duration] 0. */
    fun report(ticket: String, at: Long, duration: Long, state: State): Go
    /** Kehrt zurück, sobald die Stelle gemerkt ist; erst danach der nächste [start] oder das Lösen der Bindung. @param ticket null = auch einen Start abbrechen, der noch wartet  @param finished bis zum Ende gesehen */
    fun stop(ticket: String?, at: Long, duration: Long, finished: Boolean = false)

    /** Wechselt in ein Kinderprofil. Hinaus geht es nur am Handy. */
    fun child(profile: String): Home
}

/** Was die Haupt-App von sich aus sagt. Kommt auf irgendeinem Faden. */
interface Ear {
    /** Sofort Schluss, danach die Startseite oder [No.text]. Betrifft es ein altes Ticket, ist nichts zu tun. */
    fun ended(ticket: String, no: No)
    /** Listen oder Profil sind anders als vorhin: neu holen, was gerade zu sehen ist. */
    fun changed()
}

/**
 * Ein geöffnetes Stück.
 * @param data steht schon an der verlangten Stelle und wird nur noch der Reihe nach gelesen, mit [stream]
 * @param length so viel kommt noch; -1 = unbekannt oder ohne Ende
 * @param why gesetzt = nicht geöffnet
 */
class Source(val data: ParcelFileDescriptor?, val length: Long = -1, val why: Why? = null)

/** Unterwegs abgerissen. Was die Haupt-App als Grund mitgibt, ist nur eines der Wörter aus [Why]. */
class CutException(val why: Why) : IOException(why.name)

fun whyOf(name: String?) = Why.entries.firstOrNull { it.name == name } ?: Why.OTHER

/**
 * Zum Lesen in der Auto-App. Reisst es ab, kommt [CutException] statt eines harmlos aussehenden Endes: wenn die Haupt-App einen Grund nannte (das prüft Android beim Ende selbst) oder wenn weniger kam als versprochen.
 * Bei einem Sender ohne Ende ist auch ein ordentliches Ende keines, das merkt der Player: [Hitch.ENDED].
 */
fun Source.stream(): InputStream = object : ParcelFileDescriptor.AutoCloseInputStream(data!!) {
    private var left = length
    // Android liest hier an der anderen Form vorbei.
    override fun read(b: ByteArray) = read(b, 0, b.size)
    override fun read(b: ByteArray, off: Int, len: Int) = cut { super.read(b, off, len) }.also { count(it, len) }
    override fun read() = cut { super.read() }.also { count(if (it < 0) -1 else 1, 1) }
    private inline fun cut(read: () -> Int) = try { read() } catch (e: IOException) { throw CutException(whyOf(e.message)) }
    private fun count(n: Int, wanted: Int) { if (left >= 0) if (n > 0) left -= n else if (n < 0 && wanted > 0 && left > 0) throw CutException(Why.OTHER) }
}
