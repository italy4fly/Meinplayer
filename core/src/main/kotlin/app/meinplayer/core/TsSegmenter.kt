package app.meinplayer.core

import java.io.ByteArrayOutputStream

/**
 * Zerlegt einen endlosen MPEG-TS-Strom an Schlüsselbildern in eigenständig abspielbare Stücke.
 * Chromecasts können rohes .ts nicht abspielen, HLS aus genau solchen Stücken aber schon.
 */
class TsSegmenter(private val targetSeconds: Double = 4.0, private val onSegment: (Segment) -> Unit) {

    class Segment(val data: ByteArray, val seconds: Double, val discontinuity: Boolean)

    private val pending = ByteArray(PACKET)
    private var pendingSize = 0

    private var pat: ByteArray? = null
    private var pmtPid = -1
    private var pmt = ByteArrayOutputStream()
    private var pmtReady: ByteArray? = null
    private var cutPid = -1
    private var hasVideo = false
    private var hevc = false

    private var current: ByteArrayOutputStream? = null
    private var startPts = -1L
    private var lastPts = -1L
    private var discontinuity = false

    fun feed(buffer: ByteArray, offset: Int, length: Int) {
        var i = offset
        val end = offset + length
        while (i < end) {
            if (pendingSize == 0 && buffer[i] != SYNC) { i++; continue } // neu synchronisieren
            val n = minOf(PACKET - pendingSize, end - i)
            System.arraycopy(buffer, i, pending, pendingSize, n)
            pendingSize += n
            i += n
            if (pendingSize == PACKET) {
                pendingSize = 0
                packet(pending)
            }
        }
    }

    /** Nach einem Verbindungsabbruch: Angefangenes verwerfen, der nächste Abschnitt schließt nicht nahtlos an. */
    fun reset() {
        pendingSize = 0
        current = null
        startPts = -1
        lastPts = -1
        discontinuity = true
    }

    private fun packet(p: ByteArray) {
        val pusi = p[1].toInt() and 0x40 != 0
        val pid = ((p[1].toInt() and 0x1F) shl 8) or (p[2].toInt() and 0xFF)
        val control = (p[3].toInt() shr 4) and 0x3
        var payload = 4
        var randomAccess = false
        if (control and 0x2 != 0) {
            val length = p[4].toInt() and 0xFF
            if (length > 0) randomAccess = p[5].toInt() and 0x40 != 0
            payload = 5 + length
        }
        val hasPayload = control and 0x1 != 0 && payload < PACKET

        when {
            pid == 0 && pusi && hasPayload -> { pat = p.copyOf(); parsePat(p, payload) }
            pid == pmtPid && hasPayload -> collectPmt(p, payload, pusi)
            pid == cutPid && pusi && hasPayload -> {
                val pts = pts(p, payload)
                if (pts >= 0) {
                    lastPts = pts
                    if (!hasVideo || randomAccess || hasKeyframe(p, payload)) maybeCut(pts, true) else maybeCut(pts, false)
                }
            }
        }
        current?.write(p, 0, PACKET)
    }

    private fun maybeCut(pts: Long, keyframe: Boolean) {
        if (current == null) {
            if (keyframe) begin(pts)
            return
        }
        // Vorzeichenrichtig über den 33-Bit-Überlauf: B-Bilder direkt nach dem Schlüsselbild liegen zeitlich knapp davor.
        var ticks = (pts - startPts) and PTS_MASK
        if (ticks > PTS_MASK / 2) ticks -= PTS_MASK + 1
        val elapsed = ticks / 90_000.0
        val jumped = elapsed > MAX_SECONDS || elapsed < -10
        // Ohne erkennbare Schlüsselbilder trotzdem irgendwann schneiden, sonst startet nie etwas.
        if (jumped || (keyframe && elapsed >= targetSeconds) || elapsed >= FORCE_SECONDS) {
            finish(if (jumped) targetSeconds else elapsed)
            if (jumped) discontinuity = true
            begin(pts)
        }
    }

    private fun begin(pts: Long) {
        val header = pat ?: return
        val table = pmtReady ?: return
        startPts = pts
        current = ByteArrayOutputStream(1 shl 20).apply { write(header); write(table) }
    }

    private fun finish(seconds: Double) {
        val out = current ?: return
        current = null
        onSegment(Segment(out.toByteArray(), seconds, discontinuity))
        discontinuity = false
    }

    private fun parsePat(p: ByteArray, payload: Int) {
        var i = payload + 1 + (p[payload].toInt() and 0xFF)
        if (i + 8 > PACKET) return
        val end = minOf(i + 3 + (((p[i + 1].toInt() and 0x0F) shl 8) or (p[i + 2].toInt() and 0xFF)) - 4, PACKET)
        i += 8
        while (i + 4 <= end) {
            val program = ((p[i].toInt() and 0xFF) shl 8) or (p[i + 1].toInt() and 0xFF)
            if (program != 0) {
                pmtPid = ((p[i + 2].toInt() and 0x1F) shl 8) or (p[i + 3].toInt() and 0xFF)
                return
            }
            i += 4
        }
    }

    private val section = ByteArrayOutputStream()

    private fun collectPmt(p: ByteArray, payload: Int, pusi: Boolean) {
        if (pusi) {
            pmt = ByteArrayOutputStream()
            section.reset()
            val from = payload + 1 + (p[payload].toInt() and 0xFF)
            if (from >= PACKET) return
            section.write(p, from, PACKET - from)
        } else {
            if (pmt.size() == 0) return
            section.write(p, payload, PACKET - payload)
        }
        pmt.write(p, 0, PACKET)
        val s = section.toByteArray()
        if (s.size < 12) return
        val length = 3 + (((s[1].toInt() and 0x0F) shl 8) or (s[2].toInt() and 0xFF))
        if (s.size < length) return
        pmtReady = pmt.toByteArray()
        pmt = ByteArrayOutputStream()

        var i = 12 + (((s[10].toInt() and 0x0F) shl 8) or (s[11].toInt() and 0xFF))
        var video = -1
        var audio = -1
        while (i + 5 <= length - 4) {
            val type = s[i].toInt() and 0xFF
            val pid = ((s[i + 1].toInt() and 0x1F) shl 8) or (s[i + 2].toInt() and 0xFF)
            when (type) {
                0x01, 0x02, 0x1B, 0x24 -> if (video < 0) { video = pid; hevc = type == 0x24 }
                0x03, 0x04, 0x0F, 0x11, 0x81, 0x87 -> if (audio < 0) audio = pid
            }
            i += 5 + (((s[i + 3].toInt() and 0x0F) shl 8) or (s[i + 4].toInt() and 0xFF))
        }
        hasVideo = video >= 0
        cutPid = if (hasVideo) video else audio
    }

    private fun pts(p: ByteArray, at: Int): Long {
        if (at + 14 > PACKET || p[at].toInt() != 0 || p[at + 1].toInt() != 0 || p[at + 2].toInt() != 1) return -1
        if (p[at + 7].toInt() and 0x80 == 0) return -1
        fun b(i: Int) = p[at + i].toLong() and 0xFF
        return ((b(9) shr 1) and 0x7 shl 30) or (b(10) shl 22) or ((b(11) shr 1) shl 15) or (b(12) shl 7) or (b(13) shr 1)
    }

    private fun hasKeyframe(p: ByteArray, at: Int): Boolean {
        var i = at + 9 + (p[at + 8].toInt() and 0xFF)
        while (i + 3 < PACKET) {
            if (p[i].toInt() == 0 && p[i + 1].toInt() == 0 && p[i + 2].toInt() == 1) {
                val b = p[i + 3].toInt() and 0xFF
                if (hevc) { if ((b shr 1) and 0x3F in listOf(16, 17, 18, 19, 20, 21, 32, 33)) return true }
                else if (b and 0x1F == 5 || b and 0x1F == 7 || b == 0xB3) return true
                i += 3
            } else i++
        }
        return false
    }

    private companion object {
        const val PACKET = 188
        const val SYNC: Byte = 0x47
        const val PTS_MASK = (1L shl 33) - 1
        const val MAX_SECONDS = 60.0
        const val FORCE_SECONDS = 15.0
    }
}
