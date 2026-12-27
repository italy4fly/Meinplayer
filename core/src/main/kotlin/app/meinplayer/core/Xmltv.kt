package app.meinplayer.core

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import java.time.LocalDate
import java.util.zip.GZIPInputStream
import javax.xml.parsers.SAXParserFactory

/** Liest XMLTV, das übliche Format für Fernsehprogramme, Stück für Stück – entpackt sind das schnell 50 MB. */
object Xmltv {
    interface Sink {
        fun channel(id: String, names: List<String>)
        /** @param complete false, wenn die Beschreibung nur ein Notbehelf aus Art und Folge ist */
        fun program(channel: String, start: Long, end: Long, title: String, description: String, complete: Boolean)
    }

    @Throws(IOException::class)
    fun read(input: InputStream, from: Long, until: Long, sink: Sink) {
        val stream = BufferedInputStream(input, 1 shl 16)
        stream.mark(2)
        val zipped = stream.read() == 0x1f && stream.read() == 0x8b
        stream.reset()
        try {
            SAXParserFactory.newInstance().newSAXParser().parse(if (zipped) GZIPInputStream(stream, 1 shl 16) else stream, Handler(from, until, sink))
        } catch (e: SAXException) {
            throw IOException("Unlesbare Programmdaten", e)
        } catch (e: IllegalArgumentException) {
            throw IOException("Unerwartete Programmdaten", e)
        }
    }

    private class Handler(val from: Long, val until: Long, val sink: Sink) : DefaultHandler() {
        private val text = StringBuilder()
        private var reading = false
        private var channel: String? = null
        private val names = mutableListOf<String>()
        private var program: String? = null
        private var start = 0L
        private var end = 0L
        private var title = ""
        private var subtitle = ""
        private var description = ""
        private var category = ""
        private var episode = ""

        /** Nichts nachladen, was die Datei verlangt. */
        override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))

        override fun startElement(uri: String?, localName: String?, qName: String, a: Attributes) {
            when (qName) {
                "channel" -> { channel = a.getValue("id"); names.clear() }
                "programme" -> {
                    start = time(a.getValue("start")) ?: 0
                    end = time(a.getValue("stop")) ?: 0
                    program = a.getValue("channel").takeIf { end > start && end > from && start < until }
                    title = ""; subtitle = ""; description = ""; category = ""; episode = ""
                }
                "display-name" -> begin(channel != null)
                "title", "sub-title", "desc", "category" -> begin(program != null)
                "episode-num" -> begin(program != null && a.getValue("system") == "onscreen")
            }
        }

        private fun begin(wanted: Boolean) { reading = wanted; text.setLength(0) }

        override fun characters(ch: CharArray, offset: Int, length: Int) { if (reading) text.append(ch, offset, length) }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            val value = if (reading) text.trim().toString() else ""
            reading = false
            when (qName) {
                "display-name" -> if (value.isNotEmpty()) names += value
                "channel" -> { channel?.let { sink.channel(it, names.distinct()) }; channel = null }
                // Mehrere Sprachen: Die erste ist die des Senders.
                "title" -> title = title.ifEmpty { value }
                "sub-title" -> subtitle = subtitle.ifEmpty { value }
                "desc" -> description = description.ifEmpty { value }
                "category" -> category = category.ifEmpty { value }
                "episode-num" -> episode = episode.ifEmpty { value }
                "programme" -> { program?.let { if (title.isNotEmpty() && title.lowercase() !in placeholders) sink.program(it, start, end, title, about(), description.isNotEmpty()) }; program = null }
            }
        }

        /** Fehlt eine Beschreibung, sagen Art der Sendung und Folge wenigstens etwas. */
        private fun about(): String {
            val folge = subtitle.takeIf { it != title && it.isNotEmpty() }
            if (description.isNotEmpty()) return (listOfNotNull(folge?.takeIf { !description.startsWith(it) }) + description).joinToString("\n").take(MAX_TEXT)
            val number = Regex("""^S(\d+)\s*E(\d+)$""").find(episode)?.destructured?.let { (s, e) ->
                // Manche Quellen schreiben ein Datum mit Uhrzeit statt der Folge hinein.
                if (s.length < 5 && e.length < 6) "Staffel ${s.toInt()}, Folge ${e.toInt()}" else null
            }
            return listOfNotNull(category.ifEmpty { null }, number, folge).joinToString(" · ").take(MAX_TEXT)
        }
    }

    /** "20261225213000 +0100" */
    internal fun time(text: String?): Long? {
        if (text == null || text.length < 12) return null
        fun digits(at: Int, n: Int): Int? {
            var v = 0
            for (i in at until at + n) { val d = text.getOrNull(i)?.minus('0') ?: return null; if (d !in 0..9) return null; v = v * 10 + d }
            return v
        }
        val day = try {
            LocalDate.of(digits(0, 4) ?: return null, digits(4, 2) ?: return null, digits(6, 2) ?: return null).toEpochDay()
        } catch (_: java.time.DateTimeException) {
            return null
        }
        val seconds = day * 86_400 + (digits(8, 2) ?: return null) * 3600 + (digits(10, 2) ?: return null) * 60 + (digits(12, 2) ?: 0)
        val sign = text.indexOfAny(charArrayOf('+', '-'), 12)
        if (sign < 0) return seconds
        val offset = (digits(sign + 1, 2) ?: return null) * 3600 + (digits(sign + 3, 2) ?: return null) * 60
        return if (text[sign] == '+') seconds - offset else seconds + offset
    }

    /** Kein Programm, sondern das Eingeständnis, dass man es noch nicht kennt. */
    private val placeholders = setOf("programm wird noch angekündigt", "to be announced", "sender nicht mehr verfügbar", "keine programminformationen", "keine informationen verfügbar")
    private const val MAX_TEXT = 2000
}
