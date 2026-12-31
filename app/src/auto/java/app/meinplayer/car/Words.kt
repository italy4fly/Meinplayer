package app.meinplayer.car

/** Was im Auto dasteht, wenn etwas nicht geht. */
internal object Words {
    const val LOGGED_OUT = "Melde dich am Handy in MeinPlayer an."
    const val LOADING = "MeinPlayer lädt noch. Das dauert einen Moment."
    const val ONLY_PHONE = "Kein Internet. Das hier liegt auf dem Handy."
    const val NOTHING = "Kein Internet, und auf dem Handy ist nichts gespeichert."
    const val STUCK = "Dein Handy überträgt gerade auf einen Fernseher. Beende das zuerst am Handy."
    const val BUSY = "Dein Zugang wird gerade benutzt, vielleicht zu Hause am Fernseher."
    const val CASTING = "Dein Handy überträgt gerade auf einen Fernseher."
    const val STILL_PHONE = " Was auf dem Handy liegt, geht trotzdem."
    const val PHONE = "Am Handy läuft jetzt etwas anderes."
    const val WAITING = "Keine Verbindung. Es geht gleich weiter …"
    const val NO_NET = "Kein Internet."
    const val KEPT = " Die Stelle ist gemerkt."
    const val DEAD_CHANNEL = "Dieser Sender läuft gerade nicht."
    const val DEAD_FILM = "Das gibt es beim Anbieter nicht mehr."
    const val EXPIRED = "Dein Abo ist abgelaufen."
    const val GOES_ON = " Was auf dem Handy liegt, geht weiterhin."
    const val SERVER = "Der Anbieter antwortet gerade nicht."
    const val NOT_ALLOWED = "Das ist hier nicht freigegeben. Frag Mama oder Papa."
    /** Ob es etwas nicht gibt oder nur hier nicht, wird nicht verraten. */
    fun none(child: Boolean) = if (child) NOT_ALLOWED else "Das gibt es hier nicht."
    const val PROFILE = "Am Handy wurde das Profil gewechselt."
    const val FILE_GONE = "Dieser Download ist nicht mehr auf dem Handy."
    const val FORMAT = "Das kann das Handy nicht abspielen."
}
