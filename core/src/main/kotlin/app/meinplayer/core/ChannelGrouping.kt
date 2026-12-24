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
)

object ChannelGrouping {
    /** Fasst "RTL HD", "RTL FHD", "RTL HEVC" … zu einem Sender mit mehreren Qualitäten zusammen. */
    fun group(streams: List<RawLive>): List<LiveChannel> {
        val groups = LinkedHashMap<String, MutableList<Pair<RawLive, Names.Parsed>>>()
        for (s in streams) {
            if (Names.isSeparator(s.name)) continue
            val parsed = Names.parseChannel(s.name)
            val key = Names.key(parsed.name).ifEmpty { "id${s.streamId}" }
            groups.getOrPut(key) { mutableListOf() }.add(s to parsed)
        }
        return groups.map { (key, members) ->
            LiveChannel(
                key = key,
                name = members.first().second.name,
                logo = members.firstNotNullOfOrNull { it.first.logo },
                number = members.minOf { it.first.number },
                categoryIds = members.flatMap { it.first.categoryIds }.distinct(),
                variants = members
                    .distinctBy { it.first.streamId }
                    .map { (raw, p) -> LiveVariant(raw.streamId, raw.name, p.quality, p.hevc, raw.archiveDays) }
                    .sortedWith(compareByDescending<LiveVariant> { it.quality.rank }.thenBy { it.hevc }),
                adult = members.any { it.first.adult },
            )
        }
    }
}
