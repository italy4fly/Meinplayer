package app.meinplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import java.io.ByteArrayOutputStream

// Für Bilder, auf denen Plakate zählen: erfundene Namen und gemalte Plakate, gleich für Handy, Fold und Fernseher.

internal val SKIES = listOf(0xFF173A5E to 0xFFF0A35E, 0xFF1F5B57 to 0xFFE9C46A, 0xFF4A2A5C to 0xFFF08A8A, 0xFF20486B to 0xFFBFE3F2, 0xFF6B2F2A to 0xFFF6C177, 0xFF2B3F73 to 0xFFB8C4F5, 0xFF2F5D3A to 0xFFE8E3A0)
internal val NAMES = listOf(
    "Super RTL" to "Lümmelland", "RTLZWEI" to "Zweiklang", "Das Erste" to "Kanal Eins", "ZDF" to "Nordblick", "RTL" to "Citywelle", "SAT.1" to "Saturnia", "ProSieben" to "Filmkiste", "VOX" to "Wohnzimmer Plus", "kabel eins" to "Retroplex",
    "3sat" to "Kultur Drei", "ARTE" to "Lichtspiel", "Tele 5" to "Kultwelle", "DMAX" to "Werkraum", "ServusTV" to "Bergblick", "ORF 1" to "Alpenkanal", "SRF 1" to "Seekanal", "KiKA" to "Kinderinsel",
    "Der Schuh des Manitu" to "Silberwald", "Das Boot" to "Die letzte Fähre", "Good Bye, Lenin!" to "Zwölf Laternen", "Lola rennt" to "Nachtzug nach Arvik", "Das Leben der Anderen" to "Die Kartografin", "Im Westen nichts Neues" to "Lichter über Tarn",
    "Metropolis" to "Kupfermond", "Nosferatu" to "Der Uhrendieb", "Victoria" to "Sommer im Heu", "Toni Erdmann" to "Das blaue Haus", "Systemsprenger" to "Gletscherlicht", "Der Untergang" to "Sturm am Deich",
    "Der Räuber Hotzenplotz" to "Die kleine Eule Fips", "Die Biene Maja" to "Das Mondschaf", "Das Sams" to "Pelle und der Wal", "Krieg der Knöpfe" to "Die Baumhausbande",
    "Dark" to "Hafenlichter", "Babylon Berlin" to "Station Polar", "Tatortreiniger" to "Die Glasbläser", "Stromberg" to "Nebelküste", "Der Pass" to "Talwärts", "4 Blocks" to "Revier Nord",
    "Tatort: Borowski und das Meer" to "Hafenkrimi: Die stille Bucht", "Sportschau" to "Sportabend", "Tagesschau" to "Abendnachrichten", "Tagesthemen" to "Nachtjournal Extra", "Maischberger" to "Runde am Abend", "Borowski" to "Die Kommissarin",
    "Michael Herbig, Christian Tramitz, Sky du Mont" to "Mira Falkenried, Jonas Tellmar, Ada Quistorp", "Michael Herbig" to "Theo Brandwick", "Komödie, Western" to "Drama, Abenteuer",
)

/** Himmel, Mond und Hügel, aus zwei Farben gemalt. */
internal fun scenery(w: Int, h: Int, a: Int, b: Int): ByteArray {
    val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val paint = Paint(Paint.ANTI_ALIAS_FLAG); val c = Canvas(image)
    fun mix(x: Int, y: Int, t: Float) = androidx.core.graphics.ColorUtils.blendARGB(x, y, t)
    val seed = (a xor b) ushr 4 and 0xFF
    paint.shader = LinearGradient(0f, 0f, 0f, h * .8f, intArrayOf(a, mix(a, b, .35f), b), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w + 0f, h + 0f, paint)
    val x = w * (.3f + seed % 5 * .11f); val y = h * (.26f + seed % 3 * .05f); val r = minOf(w, h) * .13f
    paint.shader = RadialGradient(x, y, r * 4.5f, mix(b, -1, .5f) and 0xFFFFFF or (0x99 shl 24), 0, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w + 0f, h + 0f, paint)
    paint.shader = null; paint.color = mix(b, -1, .7f); c.drawCircle(x, y, r, paint)
    for (i in 0..3) {
        paint.color = mix(mix(b, a, .35f + i * .2f), 0xFF0B1018.toInt(), .25f + i * .2f)
        val path = android.graphics.Path(); path.moveTo(0f, h + 0f)
        for (s in 0..60) { val t = s / 60f; path.lineTo(w * t, h * (.52f + i * .11f) + h * .05f * (kotlin.math.sin(t * (5 + i * 2) + seed + i * 1.7f) + .6f * kotlin.math.sin(t * (11 + i * 3) + seed * 1.3f))) }
        path.lineTo(w + 0f, h + 0f); path.close(); c.drawPath(path, paint)
    }
    return ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}
