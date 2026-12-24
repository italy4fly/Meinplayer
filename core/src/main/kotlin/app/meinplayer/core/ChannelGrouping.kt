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
    val hasEpg: Boolean = false,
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
        return groups.flatMap { (key, members) ->
            val byCountry = members.groupBy { it.country }
            // Nur trennen, wenn es wirklich mehrere Länder-Ausgaben gibt ("Sky Sport 1" in DE und AT).
            if (byCountry.size == 1 || borderless.any(key::startsWith)) listOf(channel(key, null, members))
            else byCountry.map { (country, part) -> if (country == "DE") channel(key, null, part) else channel(key + country.lowercase(), country, part) }
        }.distinctBy { it.key }
    }

    private fun channel(key: String, country: String?, members: List<Member>) = LiveChannel(
        key = key,
        name = members.first().parsed.name + if (country != null) " ($country)" else "",
        logo = members.firstNotNullOfOrNull { it.raw.logo },
        number = members.minOf { it.raw.number },
        categoryIds = members.flatMap { it.raw.categoryIds }.distinct(),
        variants = members.distinctBy { it.raw.streamId }
            .map { LiveVariant(it.raw.streamId, it.raw.name, it.parsed.quality, it.parsed.hevc, it.raw.archiveDays, it.raw.hasEpg) }
            .sortedWith(compareByDescending<LiveVariant> { it.quality.rank }.thenBy { it.hevc }),
        adult = members.any { it.raw.adult },
    )
}
