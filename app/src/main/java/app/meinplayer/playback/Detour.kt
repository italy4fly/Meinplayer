package app.meinplayer.playback

/**
 * Was über einen Abriss bekannt ist.
 * @param silent es kam einfach nichts mehr, ohne Fehler
 * @param worked diese Quelle lief schon  @param ever irgendeine Quelle lief schon
 * @param more es gibt noch eine andere Quelle  @param moved das Gerät hat eben das Netz gewechselt
 */
internal class Break(
    val live: Boolean, val http: Int?, val format: Boolean, val silent: Boolean, val online: Boolean, val worked: Boolean, val ever: Boolean, val retries: Int, val more: Boolean,
    val sinceStart: Long, val sinceLost: Long, val several: Boolean, val exhausted: Boolean, val awaiting: Boolean, val moved: Boolean = false,
)

/** Wie es danach weitergeht. Gilt am Handy und für MeinPlayer Auto. */
internal enum class Detour {
    /** Auf das Netz warten. */ NET,
    /** Der Platz wurde eben erst frei: einen Moment warten. */ HANDED,
    /** Über einen anderen Zugang. */ LINE,
    /** Dieselbe Quelle nochmals. */ SAME,
    /** Die nächste Quelle: anderes Format oder andere Qualität. */ NEXT,
    /** Alles probiert, aber es lief schon: in Ruhe von vorn. */ LATER,
    /** Aufgeben. */ END;

    companion object {
        /** So lange lohnt sich das Warten auf ein verlorenes Netz. Danach sagt die App, was los ist. */
        const val PATIENT_MS = 5 * 60_000L

        /** Nach einem Formatfehler geht es so viel später weiter: Vielleicht ist nur diese eine Stelle beschädigt. */
        const val SKIP_MS = 5_000L
        /** Ein Sprung endet spätestens so weit vor dem Schluss. Ganz am Ende gälte es als gesehen. */
        const val TAIL_MS = 10_000L

        fun of(b: Break): Detour {
            // Ohne Netz hilft kein Versuch, auch keine andere Qualität.
            if (b.http == null && !b.format && !b.online) return NET
            // Eben erst von einem anderen Gerät übernommen: Der Anbieter merkt gleich, dass dort Schluss ist. Mit mehreren Zugängen wartet schon das Wechseln.
            if (refuses(b.http) && !b.several && !b.worked && b.awaiting) return HANDED
            if (refuses(b.http) && b.several && !b.exhausted && (!b.worked || b.retries > 0)) return LINE
            // Ein toter Sender mit vielen Varianten soll nicht minutenlang laden.
            if (!(b.live && !b.ever && b.sinceStart > 40_000)) {
                // Lief es schon, kann das Gerät das Format. Dann war es ein Aussetzer, und der kommt selten zweimal.
                if (b.format && b.worked && b.retries < 1) return SAME
                if (!b.format && b.retries < 3 && (b.worked || b.moved || !b.live && b.http == null)) return SAME
                if (b.more) return NEXT
            }
            // Lief es eben noch und antwortet nun niemand, ist meist das Internet weg, obwohl das WLAN noch steht.
            return if (b.http == null && !b.format && !b.silent && b.ever && b.sinceLost < PATIENT_MS) LATER else END
        }
    }
}
