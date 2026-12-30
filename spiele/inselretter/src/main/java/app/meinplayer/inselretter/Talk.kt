package app.meinplayer.inselretter

import app.meinplayer.spiel.up

/** Alle Sätze, die von der Insel abhängen. Kurz, freundlich, und nie heisst etwas falsch. */
val COUNTS = listOf("Einmal.", "Zweimal.", "Dreimal.", "Viermal.", "Fünfmal.")
private val NUMBERS = listOf("", "ein", "zwei", "drei", "vier", "fünf")

internal fun some(g: Goods, n: Int) = if (n == 1) g.word.some else "${NUMBERS[n.coerceIn(0, 5)]} ${g.many}"

/** Was ein Tier möchte. [left] ist, was davon noch fehlt. */
internal fun Friend.asks(left: Int = n) = when { wish == Wish.VISIT -> "${beast.word.who.up()} möchte Besuch."; wish == Wish.HOME -> "${beast.word.who.up()} möchte nach Hause."; else -> "${beast.word.who.up()} möchte ${if (left < n) "noch " else ""}${some(wish.goods!!, left)}." }

/** Für selbst gebaute Inseln: Was hier zu tun ist, sagt die Insel selbst. */
internal fun Isle.story() = friends.map { it.asks() }.distinct().joinToString(" ")

/** Was im Weg ist, und die Frage, wie es weitergeht. */
internal fun wall(g: Ground?, h: Helper) = when (g) {
    null -> "Hier hört die Karte auf."
    Ground.WATER, Ground.FERRY -> "Oh, hier ist Wasser."
    Ground.TREE -> "Da steht ein Baum."
    Ground.ROCK -> "Oh, ein hoher Felsen."
    Ground.EARTH -> "Hier ist ein Erdhügel."
    Ground.FOG -> "Hier ist dichter Nebel."
    Ground.DRAW -> "Die Brücke ist noch oben. Irgendwo ist eine Kurbel."
    else -> "Hier hält ${h.called} an."
} + " Wie geht es weiter?"

/** Die Fahrt ist zu Ende, und jemand wartet noch. */
internal fun Isle.waits(s: Scene, who: Int): String {
    s.aboard(who).firstOrNull()?.let { return "${friends[it].beast.word.who.up()} sitzt schon auf dem Wagen. Fahr zu ${if (friends[it].beast.word.he == "sie") "ihrem" else "seinem"} Haus." }
    val here = friends.indices.firstOrNull { friends[it].cell == s.at[who] && s.need[it] > 0 } ?: friends.indices.first { s.need[it] != 0 }
    val f = friends[here]
    return if (f.cell == s.at[who] || f.wish.goods != null && s.need[here] < f.n) f.asks(s.need[here]) else "Bis hierher reicht der Weg. ${f.beast.word.who.up()} wartet auf dich."
}

/** Zweimal dasselbe Tier klänge seltsam, dann freuen sich einfach alle. */
internal fun Isle.thanks(crew: List<Helper>) = (if (friends.distinctBy { it.beast }.size < friends.size) "alle" else friends.map { it.beast.word.who }.let { n -> n.dropLast(1).joinToString(", ") + (if (n.size > 1) " und " else "") + n.last() }).up() + (if (friends.size > 1) " freuen sich. Danke, " else " freut sich. Danke, ") + crew.joinToString(" und ") { it.called } + "."
