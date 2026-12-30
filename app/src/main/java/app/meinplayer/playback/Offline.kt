package app.meinplayer.playback

import java.io.File

/** Was der Player von den Downloads wissen muss. Ohne sie bleibt alles, wie es war. */
interface Offline {
    /** Die fertige Datei zu diesem Film oder dieser Folge, falls sie da ist. */
    fun file(item: Playable): File?
    /** Wie [KidsGate.blocked], aber auch ohne Netz und ohne Katalog zu beantworten. */
    fun blocked(item: Playable): String?
    /** Gleich öffnet der Player einen Stream: Ein laufender Download hört sofort auf. @return der Zugang, den der Anbieter seinetwegen vielleicht noch mitzählt */
    fun giveWay(): String?
    /** Wartet ein Download darauf, dass niemand mehr schaut? */
    val waiting: Boolean
    /** Kostet das Netz gerade nichts? */
    val freeNet: Boolean
}
