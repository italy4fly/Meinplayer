package app.meinplayer.klotzhafen

/** Die Probe-App ist das Spiel und sonst nichts: ein Spielstand, keine Spielzeit. Wer fertig ist, ist auch aus der Übersicht der offenen Apps weg. */
class MainActivity : HarbourActivity() {
    override fun leave() = finishAndRemoveTask()
}
