package app.meinplayer.heldenkino

// Eigene Datei: Lägen diese Helfer bei den Listen in Film.kt, warteten beim Start beide aufeinander.

/** Ein Wort mit allem, was man für einen richtigen deutschen Satz braucht: wer, wen, wem, „ihn“ und „er“. */
class Noun(val who: String, val whom: String, val toWhom: String, val he: String, val him: String, val some: String = whom) {
    val named get() = who.up()
    /** Wie man jemanden ruft: „der kleine Drache“, aber „kleiner Drache“. */
    val call get() = who.substringAfter(' ').let { if (who.startsWith("der ") && ' ' in it) it.replaceFirst("e ", "er ") else it }
}
fun String.up() = replaceFirstChar(Char::uppercase)
internal fun der(n: String, bent: String = n, some: String = "einen $bent") = Noun("der $n", "den $bent", "dem $bent", "er", "ihn", some)
internal fun die(n: String, bent: String = n) = Noun("die $n", "die $n", "der $bent", "sie", "sie", "eine $n")
internal fun das(n: String, bent: String = n, some: String = "ein $n") = Noun("das $n", "das $n", "dem $bent", "es", "es", some)
