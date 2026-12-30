package app.meinplayer.heldenkino

import app.meinplayer.spiel.literals

/** Alles, was das Heldenkino sagen kann. */
fun cinemaTexts(): Set<String> {
    val out = LinkedHashSet(literals("spiele/heldenkino/src/main/java/app/meinplayer/heldenkino", "Play", "Show", "Hero", "Film"))
    for (n in NAMES) out += listOf("Willkommen zurück im Heldenkino. $n wartet schon auf dich.", "$n.", "$n macht Ferien. Der Pfeil macht es rückgängig.", "$n ist wieder da.", "Das ist $n! Bereit für einen Film?", "Hier spielt $n mit.", "$n macht Pause.", "Auch $n ist dabei.")
    for (t in Tab.entries) for (i in 0 until t.size) out += t.spoken(i)
    for (a in Area.entries) { out += a.spoken; for (i in 0 until a.size) out += a.spoken(i) }
    fun film(a: Hero, b: Hero?, p: Panel) { val f = Film(1, listOfNotNull(a, b), List(4) { if (it == 3) p.copy(light = Light.entries[(p.light.ordinal + 1) % 4]) else p }); out += f.intro; for (t in tell(f)) { out += t.opening; out += t.action } }
    // Der Name steht nie mit Gast oder Ding im selben Satz, darum genügt es, beides einzeln durchzugehen.
    for (d in Deed.entries) for (w in Power.entries) for (m in Mood.entries) {
        for (n in NAMES.indices) film(Hero(1, power = w, name = n), null, Panel(mood = m, deed = d))
        for (two in listOf(false, true)) {
            val a = Hero(1, power = w); val b = Hero(2, name = 1).takeIf { two }
            for (g in Guest.entries) for (q in Prop.entries) film(a, b, Panel(guest = g, prop = q, mood = m, deed = d))
            if (m == Mood.SAD) for (p in Place.entries) for (l in Light.entries) film(a, b, Panel(p, l, deed = d))
        }
    }
    for (n in NAMES.indices) for (k in listOf(n, (n + 1) % NAMES.size)) out += Film(1, listOf(Hero(1, name = n), Hero(2, name = k)), listOf(Panel(deed = Deed.MEET))).intro
    return out
}
