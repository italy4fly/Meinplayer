package app.meinplayer.inselretter

import app.meinplayer.spiel.literals

/** Alles, was die Inselretter sagen können. [guests]: Namen von Helden, die zu Besuch kommen. */
fun isleTexts(guests: List<String>): Set<String> {
    val out = LinkedHashSet(literals("spiele/inselretter/src/main/java/app/meinplayer/inselretter", "Play", "Talk", "Missions", "Isle", "Build"))
    for (n in guests) out += "Willkommen zurück auf den Inseln. $n ist zu Besuch."
    for (h in Helper.entries) {
        out += listOf(h.spoken, "Zuerst fährt ${h.called}. Leg den Weg.", "Leg den Weg für ${h.called}.", "Der Weg für ${h.called}.", "Jetzt ist ${h.called} dran.", "Schau den Weg für ${h.called} an.", "Vielleicht hilft ${h.called}. ${h.spoken.substringAfter(". ")}")
        for (g in Ground.entries + null) out += wall(g, h)
    }
    for (b in Beast.entries) {
        val who = b.word.named; out += listOf("$who.", "$who sitzt schon auf dem Wagen. Fahr zu ${if (b.word.he == "sie") "ihrem" else "seinem"} Haus.", "Bis hierher reicht der Weg. $who wartet auf dich.")
        for (w in Wish.entries) for (n in 1..MOST_WISHED) for (left in 1..n) out += Friend(b, 0, w, n).asks(left)
        for (c in Beast.entries) for (h in Helper.entries) out += Isle(FRESH.cells, listOf(Friend(b, 0), Friend(c, 1))).thanks(listOf(h))
    }
    for (h in Helper.entries) for (k in Helper.entries) if (h != k) out += Isle(FRESH.cells, listOf(Friend(Beast.LAMB, 0))).thanks(listOf(h, k))
    return out
}
