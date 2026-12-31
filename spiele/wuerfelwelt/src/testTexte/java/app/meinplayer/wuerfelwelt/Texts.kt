package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.literals

/** Alles, was in der Würfelwelt gesagt werden kann. */
fun cubeTexts(): Set<String> = LinkedHashSet(literals("spiele/wuerfelwelt/src/main/java/app/meinplayer/wuerfelwelt", "Play", "Plans", "Mix", "Talk", "Names")).apply {
    // Die Skizzen der Baupläne sind keine Sätze.
    removeAll { '/' in it }
    for (p in PLANS) { for (a in p.asks) { add(a.wants()); add(a.sum()); add(a.count()) }; add(p.start); add(p.done); p.question?.let(::add) }
}
