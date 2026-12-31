package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.up

// Alle Sätze, die erst beim Spielen zusammengesetzt werden. Zahlen kommen nur auf den Rechenblättern der Baupläne vor, und die stehen fest: So bleibt die Zahl der Aufnahmen klein.

private val NUMBERS = listOf("null", "eins", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun", "zehn", "elf", "zwölf", "dreizehn", "vierzehn", "fünfzehn")
private val Block.many get() = when (this) { Block.STONE -> "Steine"; Block.PLANK -> "Bretter"; Block.BRICK -> "Ziegel"; else -> "Würfel" }

/** Zwei Sätze, die sich mehrere Pläne teilen, und die Frage dazu. */
fun Ask.wants() = "Du brauchst ${NUMBERS[need]} ${block.many}. ${NUMBERS[have].up()} hast du schon. Wie viele fehlen noch?"
fun Ask.sum() = "${NUMBERS[have].up()} und ${NUMBERS[need - have]} sind ${NUMBERS[need]}."
/** Zählt alle Plätze ab. Nach zehn beginnt ein neuer Satz, sonst wird die Aufnahme zu lang. */
fun Ask.count() = (1..need).chunked(10).joinToString(" ") { t -> t.joinToString(", ") { NUMBERS[it] }.up() + "." }
/** So viele Würfel hat ein Bündel: die richtige Zahl und zwei Nachbarn, immer aus eins bis sechs, der Grösse nach. */
fun bundles(left: Int): List<Int> { val a = (left - 1).coerceIn(1, 4); return listOf(a, a + 1, a + 2) }
