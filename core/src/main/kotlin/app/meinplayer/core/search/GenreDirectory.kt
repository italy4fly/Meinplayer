package app.meinplayer.core.search

/**
 * Genres vieler Filme zum Nachschlagen, für alles, wozu der Anbieter keines nennt. Eine beschädigte Datei weiss einfach nichts.
 * Was hier steht, dient nur der Suche und gehört nie an den Film selbst: Sonst entfiele bei Kindern die Prüfung vor dem Abspielen.
 */
@Suppress("UNUSED_PARAMETER")
class GenreDirectory(bytes: ByteArray) {
    /** @return die Bits aus [Genre], 0 = unbekannt */
    fun genres(name: String, year: Int?): Int = 0
}
