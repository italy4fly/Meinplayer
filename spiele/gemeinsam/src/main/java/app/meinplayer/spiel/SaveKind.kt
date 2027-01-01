package app.meinplayer.spiel

/** Was MeinPlayer über die Spielstände eines Spiels wissen muss, ohne es zu öffnen. Läuft abseits des Hauptfadens. */
interface SaveKind {
    /** Fassung des Formats. Sie steigt erst, wenn ältere Spiele es nicht mehr lesen können. */
    val form: Int
    /** Nur was das Kind geschaffen hat, ohne Seite, Blick, Nacht und Rückgängig: Gleich heisst, dass niemand etwas gebaut hat. null = unlesbar, "" = noch nichts gebaut. */
    fun core(text: String): String?
    /** Fängt [now] von vorn an, statt [was] weiterzuführen? Dann wird der bisherige Stand aufgehoben, sonst verschwände er auf allen Geräten. */
    fun anew(was: String, now: String) = core(now) == "" && core(was) != ""
    /** Für die Eltern, etwa „14 Teile im Hafen“. */
    fun line(text: String): String
}

/** „1 Held“ und „3 Helden“; null, wenn es nichts zu zählen gibt. */
fun count(n: Int, one: String, many: String) = when (n) { 0 -> null; 1 -> "1 $one"; else -> "$n $many" }
/** Was da ist, mit Kommas dazwischen; null, wenn gar nichts da ist. */
fun listing(vararg parts: String?) = parts.filterNotNull().joinToString(", ").ifEmpty { null }
const val NOTHING_YET = "Noch nichts gebaut"
