package app.meinplayer.klotzhafen

import app.meinplayer.spiel.literals

/** Alles, was der Klotzhafen sagen kann. [guests]: Namen von Helden, die zu Besuch kommen. */
fun harbourTexts(guests: List<String>): Set<String> = literals("klotzhafen/spiel/src/main/java/app/meinplayer/klotzhafen", "Play", "Ideas", "Town") + guests.map { "Hallo. Schön, dass du da bist. $it ist zu Besuch." }
