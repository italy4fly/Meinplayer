package app.meinplayer.spiel

/** Was MeinPlayer über die Spielstände eines Spiels wissen muss, ohne es zu öffnen. Läuft abseits des Hauptfadens. */
interface SaveKind {
    /** Fassung des Formats. Sie steigt erst, wenn ältere Spiele es nicht mehr lesen können. */
    val form: Int
    /** Nur was das Kind geschaffen hat, ohne Seite, Blick, Nacht und Rückgängig: Gleich heisst, dass niemand etwas gebaut hat. null = unlesbar, "" = noch nichts gebaut. */
    fun core(text: String): String?
    /** Für die Eltern, etwa „14 Teile im Hafen“. */
    fun line(text: String): String
}
