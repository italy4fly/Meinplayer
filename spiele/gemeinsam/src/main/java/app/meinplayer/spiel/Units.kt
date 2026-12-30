package app.meinplayer.spiel

/** Nach so vielen Zeichen ist ein Satz lang genug, um allein aufgenommen zu werden. „Danke.“ oder „Gute Nacht.“ klängen für sich abgehackt. */
private const val ALONE = 12
private val END = Regex("(?<=[.!?]) +")

/**
 * Zerlegt einen Text in die Stücke, die einzeln aufgenommen sind: jeder Satz für sich, ein ganz kurzer zusammen mit dem davor, am Anfang mit dem danach.
 * So brauchen Texte, die sich nur neu zusammensetzen, keine neuen Aufnahmen. Dieselbe Regel gilt für die Satzliste und fürs Abspielen.
 */
fun units(text: String): List<String> {
    val out = ArrayList<String>()
    for (s in text.trim().split(END)) if (s.isNotEmpty()) { if (out.isNotEmpty() && (s.length < ALONE || out.size == 1 && out[0].length < ALONE)) out[out.lastIndex] += " $s" else out += s }
    return out
}

/** Unter diesem Namen liegt eine Aufnahme, siehe werkzeug/stimme/aufnehmen.py. */
fun key(unit: String) = "s" + java.security.MessageDigest.getInstance("SHA-1").digest(unit.toByteArray()).take(6).joinToString("") { "%02x".format(it) }
