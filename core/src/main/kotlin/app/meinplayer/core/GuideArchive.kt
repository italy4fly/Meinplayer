package app.meinplayer.core

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile

/**
 * Das Programm einer Quelle auf der Festplatte. Im Speicher liegt nur das Verzeichnis der Sender;
 * das Programm eines Senders wird erst gelesen, wenn es jemand sehen will. Das dauert wenige Millisekunden.
 */
class GuideArchive(private val file: File) {
    /** @param full false, wenn die Beschreibung nur ein Notbehelf ist */
    class Show(val program: Program, val full: Boolean)

    /** @param keys nach diesen Namen findet man den Sender, ohne sie beim Öffnen neu auszurechnen */
    private class Entry(val keys: List<String>, val idKey: String, val looseKeys: List<String>, val offset: Long, val length: Int, val lastEnd: Long)
    private class Index(val etag: String?, val loadedAt: Long, entries: List<Entry>) {
        val exact = HashMap<String, Entry>()
        val loose = HashMap<String, Entry>()
        init {
            // Richtige Namen gehen vor, interne Kennungen der Quelle helfen nur aus.
            for (e in entries) for (k in e.keys) exact.putIfAbsent(k, e)
            for (e in entries) exact.putIfAbsent(e.idKey, e)
            for (e in entries) for (k in e.looseKeys) loose.putIfAbsent(k, e)
            exact.remove(""); loose.remove("")
        }
    }

    @Volatile private var index: Index? = null

    val etag get() = index?.etag
    val loadedAt get() = index?.loadedAt ?: 0

    /** @return true, wenn jetzt erst etwas geladen wurde */
    @Synchronized fun open(): Boolean {
        if (index != null || !file.exists()) return false
        try {
            index = DataInputStream(file.inputStream().buffered()).use(::readIndex)
        } catch (_: IOException) {
            // Beschädigt, zum Beispiel weil beim Schreiben der Strom weg war: weg damit, es wird neu geladen.
            file.delete()
        } catch (_: RuntimeException) {
            file.delete()
        }
        return index != null
    }

    private fun readIndex(d: DataInputStream): Index {
        val size = file.length()
        fun sane(ok: Boolean) { if (!ok) throw IOException("Beschädigte Programmdaten") }
        fun keys() = List(d.readInt().also { sane(it in 0..99) }) { d.readUTF() }
        sane(d.readInt() == FORMAT)
        val etag = d.readUTF().ifEmpty { null }
        val loadedAt = d.readLong()
        val body = d.readInt().toLong()
        val entries = List(d.readInt().also { sane(it in 1..size / 8) }) {
            Entry(keys(), d.readUTF(), keys(), body + d.readInt(), d.readInt(), d.readLong()).also { sane(it.offset >= body && it.length > 0 && it.offset + it.length <= size) }
        }
        return Index(etag, loadedAt, entries)
    }

    /** @param exact genau dieser Sender; sonst auch ein anderes Regionalprogramm desselben Senders */
    private fun find(keys: List<GuideNames.Keys>, now: Long, exact: Boolean): Entry? {
        val index = index ?: return null
        fun hit(e: Entry?) = e?.takeIf { it.lastEnd > now }
        return if (exact) keys.firstNotNullOfOrNull { hit(index.exact[it.exact]) }
        else keys.firstNotNullOfOrNull { k -> k.loose?.let { hit(index.exact[it] ?: index.loose[it]) } ?: hit(index.loose[k.exact]) }
    }

    fun has(keys: List<GuideNames.Keys>, now: Long) = find(keys, now, true) != null || find(keys, now, false) != null

    /** Alles Bekannte ab heute, nach Zeit geordnet, oder null, wenn die Quelle den Sender nicht kennt. */
    @Synchronized fun shows(keys: List<GuideNames.Keys>, now: Long, exact: Boolean): List<Show>? {
        val entry = find(keys, now, exact) ?: return null
        val bytes = ByteArray(entry.length)
        try {
            RandomAccessFile(file, "r").use { it.seek(entry.offset); it.readFully(bytes) }
            val d = DataInputStream(bytes.inputStream())
            val all = ArrayList<Show>()
            while (d.available() > 0) {
                val start = d.readLong()
                val end = d.readLong()
                if (end <= start) throw IOException("Beschädigte Programmdaten")
                val full = d.readBoolean()
                all += Show(Program(title = d.readUTF(), description = d.readUTF(), start = start, end = end, serverStart = null, hasArchive = false), full)
            }
            return tidy(all)
        } catch (_: IOException) {
            index = null
            file.delete()
            return null
        }
    }

    /** Doppelte Einträge weg, und nie zwei Sendungen gleichzeitig. */
    private fun tidy(all: List<Show>): List<Show> {
        val sorted = all.sortedBy { it.program.start }.distinctBy { it.program.start }
        return sorted.mapIndexed { i, s ->
            val next = sorted.getOrNull(i + 1)?.program?.start
            if (next != null && next < s.program.end) Show(s.program.copy(end = next), s.full) else s
        }
    }

    /** Liest eine XMLTV-Datei ein. Erst wenn alles brauchbar ist, ersetzt sie die bisherige. */
    @Throws(IOException::class)
    fun replace(input: InputStream, etag: String?, now: Long) {
        val known = LinkedHashMap<String, List<String>>()
        class Body { val bytes = ByteArrayOutputStream(1 shl 12); val out = DataOutputStream(bytes); var lastEnd = 0L }
        val bodies = HashMap<String, Body>()
        Xmltv.read(input, now - PAST, now + FUTURE, object : Xmltv.Sink {
            override fun channel(id: String, names: List<String>) { if (!GuideNames.isNamesake(id)) known[id] = names }
            override fun program(channel: String, start: Long, end: Long, title: String, description: String, complete: Boolean) {
                val body = bodies.getOrPut(channel, ::Body)
                body.out.run { writeLong(start); writeLong(end); writeBoolean(complete); writeUTF(title.take(300)); writeUTF(description) }
                body.lastEnd = maxOf(body.lastEnd, end)
            }
        })
        val filled = known.mapNotNull { (id, names) -> bodies[id]?.let { Triple(id, names.map(GuideNames::keys), it) } }
        if (filled.none { it.third.lastEnd > now }) throw IOException("Programmdaten ohne Programm")

        val head = ByteArrayOutputStream()
        var offset = 0
        DataOutputStream(head).run {
            fun keys(all: List<String>) = all.distinct().take(99).let { writeInt(it.size); it.forEach(::writeUTF) }
            writeInt(filled.size)
            for ((id, names, b) in filled) {
                keys(names.map { it.exact }); writeUTF(GuideNames.keys(id).exact); keys(names.mapNotNull { it.loose })
                writeInt(offset); writeInt(b.bytes.size()); writeLong(b.lastEnd)
                offset += b.bytes.size()
            }
        }
        val tmp = File(file.path + ".tmp")
        try {
            FileOutputStream(tmp).use { raw ->
                val d = DataOutputStream(raw.buffered())
                d.writeInt(FORMAT)
                d.writeUTF(etag.orEmpty())
                d.writeLong(now)
                d.writeInt(d.size() + 4 + head.size())
                head.writeTo(d)
                for ((_, _, b) in filled) b.bytes.writeTo(d)
                d.flush()
                raw.fd.sync()
            }
            synchronized(this) {
                if (!tmp.renameTo(file)) throw IOException("Programmdaten nicht gespeichert")
                index = null
                if (!open()) throw IOException("Programmdaten nicht lesbar")
            }
        } finally {
            tmp.delete()
        }
    }

    private companion object {
        const val FORMAT = 0x4D504731
        const val PAST = 6 * 3600L
        const val FUTURE = 8 * 86_400L
    }
}
