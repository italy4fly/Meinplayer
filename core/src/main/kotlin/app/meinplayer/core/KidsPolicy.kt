package app.meinplayer.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId

/**
 * Eine Entscheidung der Eltern. Der Name gehört dazu, weil Anbieter Nummern wiederverwenden:
 * Steckt hinter der Nummer plötzlich etwas anderes, gilt die Freigabe nicht mehr.
 * @param id "MOVIE:12" für Kategorien, sonst "movie:55", "series:7" oder "live:kika"
 */
@Serializable
data class Grant(val id: String, val name: String)

@Serializable
data class KidsAccess(
    val categories: List<Grant> = emptyList(),
    val allowed: List<Grant> = emptyList(),
    val blocked: List<Grant> = emptyList(),
    /** Viele Kindersender zeigen abends Programm für Erwachsene. */
    val daytimeOnly: Boolean = true,
    /** Eltern haben die Auswahl schon einmal bestätigt. */
    val confirmed: Boolean = false,
) {
    fun withItem(id: String, name: String, allow: Boolean) = copy(
        allowed = allowed.filter { it.id != id } + if (allow) listOf(Grant(id, Names.key(name))) else emptyList(),
        blocked = blocked.filter { it.id != id } + if (allow) emptyList() else listOf(Grant(id, Names.key(name))),
    )

    fun withCategory(type: ContentType, category: Category, allow: Boolean): KidsAccess {
        val id = KidsPolicy.categoryId(type, category.id)
        return copy(categories = categories.filter { it.id != id } + if (allow) listOf(Grant(id, category.rawName)) else emptyList())
    }
}

/**
 * Was ein Kind sehen darf. Anbieter liefern keine verlässlichen Altersangaben, deshalb ist alles zu, was die Eltern nicht geöffnet haben.
 */
class KidsPolicy(access: KidsAccess, catalog: Catalog) {
    private val allowed = access.allowed.associate { it.id to it.name }
    private val blocked = access.blocked.mapTo(HashSet()) { it.id }
    private val granted = access.categories.associate { it.id to it.name }
    private val categories = ContentType.entries.associateWith { t -> catalog.categories(t).associateBy { it.id } }

    fun allows(c: LiveChannel) = decide(ContentType.LIVE, "live:${c.key}", c.name, c.adult, c.categoryIds, null)
    fun allows(m: Movie) = decide(ContentType.MOVIE, "movie:${m.id}", m.name, m.adult, m.categoryIds, m.genre)
    fun allows(s: Series) = decide(ContentType.SERIES, "series:${s.id}", s.name, s.adult, s.categoryIds, s.genre)

    /** Nur wegen seiner Kategorie offen und ohne bekanntes Genre: Vor dem Abspielen lohnt ein Blick in die Details. */
    fun needsGenre(m: Movie) = m.genre == null && allows(m) && !allows(m.copy(genre = "Horror"))
    fun needsGenre(s: Series) = s.genre == null && allows(s) && !allows(s.copy(genre = "Horror"))

    private fun decide(type: ContentType, id: String, name: String, adult: Boolean, categoryIds: List<String>, genre: String?): Boolean {
        val own = categoryIds.mapNotNull { categories.getValue(type)[it] }
        return when {
            // Dagegen hilft auch keine Freigabe.
            adult || own.any { it.adult } || GermanFilter.isAdult(name) -> false
            id in blocked -> false
            allowed[id] != null -> allowed[id] == Names.key(name)
            unsuitable(name) || genre != null && unsuitable(genre) || own.any { unsuitable(it.rawName) } -> false
            // Sender nur einzeln: Kategorien wie "Vollprogramm" sind immer gemischt.
            type == ContentType.LIVE -> false
            else -> own.any { granted[categoryId(type, it.id)] == it.rawName }
        }
    }

    companion object {
        private val stop = Regex(
            """horror|thriller|(?<!\p{L})(erotik|krimi|krieg|true crime|slasher|splatter|mord(?!s))|(?<!\p{L})(fsk|ab)[ :\-]*(12|16|18)(?!\d)""",
            RegexOption.IGNORE_CASE,
        )
        private val kidsCategory = Regex("""(?<!\p{L})(kinder|kids(?!\p{L})|zeichentrick|cartoon|märchen)""", RegexOption.IGNORE_CASE)
        private val kidsChannels = setOf("kika", "nickjr", "nickjunior", "disneyjunior")
        private val maybeChannels = Regex("""(?<!\p{L})(super rtl|toggo|nickelodeon|nick|disney|cartoon|boomerang|junior|kinder|kids)(?!\p{L})""", RegexOption.IGNORE_CASE)

        fun categoryId(type: ContentType, id: String) = "${type.name}:$id"
        fun unsuitable(text: String) = stop.containsMatchIn(text)
        fun suggests(c: Category) = !c.adult && !unsuitable(c.rawName) && kidsCategory.containsMatchIn(c.rawName)
        fun suggests(c: LiveChannel) = !c.adult && Names.key(c.name) in kidsChannels
        fun mightSuit(c: LiveChannel) = suggests(c) || maybeChannels.containsMatchIn(c.name)

        /** Vorschlag für die erste Auswahl. Gilt erst, wenn die Eltern ihn bestätigen. */
        fun suggestion(catalog: Catalog): KidsAccess {
            var a = KidsAccess()
            for (t in listOf(ContentType.MOVIE, ContentType.SERIES)) catalog.categories(t).filter(::suggests).forEach { a = a.withCategory(t, it, true) }
            catalog.channels.filter(::suggests).forEach { a = a.withItem("live:${it.key}", it.name, true) }
            return a
        }

        /** Der Vorschlag, aber was die Eltern schon einzeln entschieden haben, bleibt so. */
        fun suggestion(catalog: Catalog, own: KidsAccess): KidsAccess {
            val s = suggestion(catalog)
            val decided = (own.allowed + own.blocked).mapTo(HashSet()) { it.id }
            return s.copy(allowed = s.allowed.filter { it.id !in decided } + own.allowed, blocked = own.blocked)
        }

        /** Liegt die Sendung vollständig zwischen 6 und 20 Uhr? */
        fun daytime(startSecs: Long, endSecs: Long = startSecs, zone: ZoneId = ZoneId.systemDefault()): Boolean {
            val start = Instant.ofEpochSecond(startSecs).atZone(zone)
            val evening = start.toLocalDate().atTime(20, 0).atZone(zone).toEpochSecond()
            return start.hour >= 6 && startSecs < evening && endSecs <= evening
        }
    }
}
