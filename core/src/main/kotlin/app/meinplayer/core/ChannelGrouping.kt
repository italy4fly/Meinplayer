package app.meinplayer.core

/** Rohdaten eines Live-Streams, wie der Anbieter sie liefert. */
data class RawLive(
    val streamId: Int,
    val name: String,
    val logo: String?,
    val number: Int,
    val categoryIds: List<String>,
    val archiveDays: Int,
    val adult: Boolean,
    val epgId: String? = null,
)

object ChannelGrouping {
    /** Diese Sender heißen überall gleich und zeigen überall dasselbe. */
    private val borderless = listOf("orf", "srf", "servustv")

    private class Member(val raw: RawLive, val parsed: Names.Parsed, val country: String)

    /** Fasst "RTL HD", "RTL FHD", "RTL HEVC" … zu einem Sender mit mehreren Qualitäten zusammen. */
    fun group(streams: List<RawLive>): List<LiveChannel> {
        val groups = LinkedHashMap<String, MutableList<Member>>()
        for (s in streams) {
            if (Names.isSeparator(s.name)) continue
            val parsed = Names.parseChannel(s.name)
            val key = Names.key(parsed.name).ifEmpty { "id${s.streamId}" }
            groups.getOrPut(key) { mutableListOf() }.add(Member(s, parsed, GermanFilter.country(s.name)))
        }
        // Zweite Runde, weil "RTL CH" und die Schweizer Ausgabe von "RTL" beim selben Schlüssel landen: zusammenlegen, nichts verlieren.
        val editions = LinkedHashMap<String, Pair<String?, MutableList<Member>>>()
        for ((key, members) in groups) {
            val byCountry = members.groupBy { it.country }
            // Nur trennen, wenn es wirklich mehrere Länder-Ausgaben gibt ("Sky Sport 1" in DE und AT).
            val split = byCountry.size > 1 && borderless.none(key::startsWith)
            for ((country, part) in if (split) byCountry else mapOf("DE" to members)) {
                val suffix = country.takeIf { it != "DE" }
                editions.getOrPut(key + suffix.orEmpty().lowercase()) { suffix to mutableListOf() }.second += part
            }
        }
        return editions.map { (key, edition) -> channel(key, edition.first, edition.second) }
    }

    private fun channel(key: String, country: String?, members: List<Member>) = LiveChannel(
        key = key,
        name = members.first().parsed.name + if (country != null) " ($country)" else "",
        logo = members.firstNotNullOfOrNull { it.raw.logo },
        number = members.minOf { it.raw.number },
        categoryIds = members.flatMap { it.raw.categoryIds }.distinct(),
        variants = members.distinctBy { it.raw.streamId }
            .map { LiveVariant(it.raw.streamId, it.raw.name, it.parsed.quality, it.parsed.hevc, it.raw.archiveDays, it.raw.epgId != null, it.raw.epgId) }
            .sortedWith(compareByDescending<LiveVariant> { it.quality.rank }.thenBy { it.hevc }),
        adult = members.any { it.raw.adult },
    )
}
