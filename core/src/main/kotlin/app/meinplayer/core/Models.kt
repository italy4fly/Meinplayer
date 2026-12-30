package app.meinplayer.core

import kotlinx.serialization.Serializable

@Serializable
data class Credentials(val server: String, val username: String, val password: String) {
    // Nie aus Versehen im Log landen lassen.
    override fun toString() = "Credentials(***)"
}

data class Account(
    val status: String,
    val expiresAt: Long?,
    val activeConnections: Int?,
    val maxConnections: Int?,
    val isTrial: Boolean,
    val formats: Set<String>,
    val timezone: String?,
)

enum class ContentType { LIVE, MOVIE, SERIES }

enum class Quality(val label: String, val rank: Int) {
    LOW("Niedrig", 0), SD("SD", 1), HD("HD", 2), FHD("Full HD", 3), UHD("4K", 4)
}

@Serializable
data class Category(
    val id: String,
    /** Name wie vom Anbieter geliefert. */
    val rawName: String,
    /** Aufgeräumter Anzeigename. */
    val name: String,
    val language: Language,
    val adult: Boolean = false,
)

@Serializable
enum class Language { GERMAN, FOREIGN, UNKNOWN }

/** Vom Nutzer gesetzte Ausnahme für eine Kategorie. */
@Serializable
enum class CategoryRule { AUTO, SHOW, HIDE }

@Serializable
data class LiveVariant(
    val streamId: Int,
    val rawName: String,
    val quality: Quality,
    val hevc: Boolean = false,
    val archiveDays: Int = 0,
    val hasEpg: Boolean = false,
    /** Kennung des Senders beim Anbieter, z. B. "DasErste.de". */
    val epgId: String? = null,
) {
    val label: String get() = quality.label + if (hevc) " · HEVC" else ""
}

@Serializable
data class LiveChannel(
    val key: String,
    val name: String,
    val logo: String?,
    val number: Int,
    val categoryIds: List<String>,
    /** Beste Qualität zuerst. */
    val variants: List<LiveVariant>,
    val adult: Boolean = false,
) {
    /** Variante mit Programmdaten – oft hat nur eine der Qualitäten welche. */
    val epgVariant: LiveVariant get() = variants.firstOrNull { it.hasEpg } ?: variants.first()
    val archive: LiveVariant? get() = variants.firstOrNull { it.archiveDays > 0 }
}

@Serializable
data class Movie(
    val id: Int,
    val name: String,
    val poster: String?,
    val rating: Double?,
    val year: Int?,
    val added: Long,
    val categoryIds: List<String>,
    val extension: String,
    val adult: Boolean = false,
    /** Liefern nur manche Anbieter schon in der Liste. */
    val genre: String? = null,
    /** Steht nur bei manchen im Namen. */
    val quality: Quality? = null,
)

@Serializable
data class Series(
    val id: Int,
    val name: String,
    val poster: String?,
    val rating: Double?,
    val year: Int?,
    val modified: Long,
    val categoryIds: List<String>,
    val genre: String? = null,
    val plot: String? = null,
    val adult: Boolean = false,
    /** Nur gelesen, wenn die Suche nach Personen eingeschaltet ist. */
    val cast: String? = null,
)

@Serializable
data class Catalog(
    val liveCategories: List<Category> = emptyList(),
    val movieCategories: List<Category> = emptyList(),
    val seriesCategories: List<Category> = emptyList(),
    val channels: List<LiveChannel> = emptyList(),
    val movies: List<Movie> = emptyList(),
    val series: List<Series> = emptyList(),
    val loadedAt: Long = 0,
    /** false, wenn der Anbieter einen Teil nicht geliefert hat – dann bald noch einmal versuchen. */
    val complete: Boolean = true,
    /** Mit dieser Auswahl an Kategorien geladen; null, wenn unbekannt. */
    val rules: Map<String, CategoryRule>? = null,
) {
    val isEmpty get() = channels.isEmpty() && movies.isEmpty() && series.isEmpty()
    fun categories(type: ContentType) = when (type) {
        ContentType.LIVE -> liveCategories
        ContentType.MOVIE -> movieCategories
        ContentType.SERIES -> seriesCategories
    }
}

data class MovieDetails(
    val plot: String?,
    val genre: String?,
    val cast: String?,
    val director: String?,
    val durationSecs: Int?,
    val backdrop: String?,
    val rating: Double?,
    val year: Int?,
    val extension: String?,
    /** Kilobit pro Sekunde, falls der Anbieter sie nennt. */
    val bitrate: Int? = null,
) {
    val bytes get() = bytes(durationSecs, bitrate)
}

/** So gross ist die Datei ungefähr. Fragen kann man den Anbieter danach nicht, ohne den Zugang zu belegen. */
private fun bytes(secs: Int?, kbit: Int?): Long? = if (secs == null || kbit == null || secs <= 0 || kbit !in 100..200_000) null else kbit * 125L * secs

@Serializable
data class Episode(
    val id: Int,
    val season: Int,
    val number: Int,
    val title: String,
    val plot: String?,
    val image: String?,
    val durationSecs: Int?,
    val extension: String,
    val bitrate: Int? = null,
) {
    val bytes get() = bytes(durationSecs, bitrate)
}

data class SeriesDetails(
    val plot: String?,
    val genre: String?,
    val cast: String?,
    val backdrop: String?,
    val episodes: List<Episode>,
) {
    val seasons: List<Int> get() = episodes.map { it.season }.distinct()
}

data class Program(
    val title: String,
    val description: String,
    /** Epochensekunden. */
    val start: Long,
    val end: Long,
    /** Startzeit in der Zeitzone des Servers, z. B. "2026-01-31 20:15:00" (für Catch-up). */
    val serverStart: String?,
    val hasArchive: Boolean,
) {
    fun progress(nowSecs: Long): Float =
        if (end <= start) 0f else ((nowSecs - start).toFloat() / (end - start)).coerceIn(0f, 1f)
}
