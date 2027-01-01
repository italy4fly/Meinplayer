package app.meinplayer.heldenkino

/** Die Vorstellung: Vorhang auf, der Comic liegt da, ein Bild nach dem anderen kommt näher und wird lebendig, dann verbeugen sich alle, und der Vorhang geht zu. */
enum class Act { OPEN, NEAR, PLAY, FAR, BOW, CLOSE, DONE }

class Show(val film: Film, private val say: (String) -> Unit, private val tone: (Tone) -> Unit, length: (String) -> Int = ::spokenTicks, private val speaking: () -> Boolean = { false }) {
    val panels = film.told
    val beats = tell(film).map { Beat(it, length) }
    /** Der Vorhang bleibt offen, bis angesagt ist, wer mitspielt. Das Ende davon darf ins erste Bild hineinreichen. */
    private val open = maxOf(190, 30 + length(film.intro))
    var act = Act.OPEN; private set
    /** Welches Bild gerade dran ist. */
    var at = 0; private set
    /** Schritte seit dieser Teil begonnen hat. */
    var tick = 0; private set
    val part get() = tick.toFloat() / span()
    /** So weit sind die Bilder, die schon gespielt wurden: Sie bleiben im Comic so stehen, wie sie zuletzt waren. */
    val seen = BooleanArray(MOST)
    val beat get() = beats[at]
    var words = ""; private set
    /** Die Kulisse wird noch gemalt: Der Film wartet einen Augenblick, statt zu ruckeln. */
    var hold = false

    private fun span() = when (act) { Act.OPEN -> open; Act.NEAR -> 75; Act.PLAY -> beat.end; Act.FAR -> 70; Act.BOW -> 430; Act.CLOSE -> 130; Act.DONE -> 1 }
    /** Nach einer Pause hört man den letzten Satz noch einmal, sonst fehlte ein Stück der Geschichte. Auch wer mitspielt, wird noch einmal angesagt. */
    fun again() { if (act == Act.OPEN) tick = minOf(tick, 104) else if ((act == Act.PLAY || act == Act.NEAR && at == 0) && words.isNotEmpty()) say(words) }
    private fun speak(text: String) { if (text.isBlank()) return; words = text; say(text) }

    fun step() {
        if (act == Act.DONE || hold && (act == Act.NEAR || act == Act.PLAY)) return
        tick++
        when (act) {
            Act.OPEN -> { if (tick == 1) { tone(Tone.CURTAIN); speak("Film ab!") }; if (tick == 105) speak(film.intro) }
            Act.PLAY -> {
                if (tick == 24) speak(beat.told.opening)
                if (tick == beat.act) speak(beat.told.action)
                sounds(panels[at].deed!!, tick - beat.act)
            }
            Act.BOW -> { if (tick == 30) speak("Ende gut, alles gut."); if (tick == 60) tone(Tone.JOY); if (tick == 200) speak("Das war dein Film.") }
            Act.CLOSE -> if (tick == 1) tone(Tone.CURTAIN)
            else -> Unit
        }
        if (tick < span()) return
        // Kein Satz wird abgeschnitten, nur weil die Kamera schon weiterwill.
        if ((act == Act.PLAY) && speaking() && beat.wait()) return
        tick = 0
        when (act) {
            Act.OPEN -> { act = Act.NEAR; tone(Tone.PAGE) }
            Act.NEAR -> act = Act.PLAY
            Act.PLAY -> { act = Act.FAR; seen[at] = true }
            Act.FAR -> if (at < panels.lastIndex) { at++; act = Act.NEAR; tone(Tone.PAGE) } else act = Act.BOW
            Act.BOW -> act = Act.CLOSE
            else -> act = Act.DONE
        }
    }

    /** Jede Tat hat höchstens zwei leise Töne: einen für die Kraft und einen für die Freude. */
    private fun sounds(deed: Deed, a: Int) {
        val power = power(film.lead.power)
        when (deed) {
            Deed.SEARCH -> { if (a == 25) tone(power); if (a == 230) tone(Tone.JOY) }
            Deed.RESCUE -> { if (a == 25) tone(power); if (a == 262) tone(Tone.JOY) }
            Deed.POWER -> { if (a == 12) tone(power); if (a == 235) tone(Tone.JOY) }
            Deed.MEND -> { if (a == 60 || a == 110) tone(Tone.CLOTH); if (a == 205) tone(Tone.JOY) }
            Deed.GIVE -> { if (a == 8) tone(Tone.POP); if (a == 185) tone(Tone.JOY) }
            Deed.FLY -> { if (a == 55 || a == 180) tone(Tone.WIND) }
            Deed.MUDDLE -> { if (a == 5) tone(Tone.WIND); if (a == 250) tone(Tone.JOY) }
            Deed.CARRY -> { if (a == 45 || a == 325) tone(Tone.POP) }
            Deed.MEET, Deed.PARTY -> if (a == 40) tone(Tone.JOY)
            Deed.COMFORT -> if (a == 200) tone(Tone.JOY)
            Deed.SLEEP -> Unit
        }
    }
}

fun power(p: Power) = when (p) { Power.WIND -> Tone.WIND; Power.LIGHT -> Tone.LIGHT; Power.WATER -> Tone.WATER; Power.PLANTS -> Tone.PLANTS; Power.MUSIC -> Tone.MUSIC; Power.RAINBOW -> Tone.RAINBOW }
