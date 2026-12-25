package app.meinplayer.data

import app.meinplayer.core.Catalog
import app.meinplayer.core.Category
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.Movie
import app.meinplayer.core.Names
import app.meinplayer.core.Series
import app.meinplayer.core.Title

/**
 * Der für ein Profil aufbereitete Katalog: gefiltert, sortiert, indiziert.
 * Was hier fehlt, gibt es für das Profil nirgends: weder in Listen und Suche noch beim Zappen.
 */
class Library(catalog: Catalog, hideAdult: Boolean, kids: KidsPolicy? = null, val profileId: String = "") {
    val loadedAt = catalog.loadedAt
    val channels: List<LiveChannel> = catalog.channels.filter { (!hideAdult || !it.adult) && kids?.allows(it) != false }
    val movies: List<Movie> = catalog.movies.filter { (!hideAdult || !it.adult) && kids?.allows(it) != false }.sortedByDescending { it.added }
    val series: List<Series> = catalog.series.filter { (!hideAdult || !it.adult) && kids?.allows(it) != false }.sortedByDescending { it.modified }

    /** Für Vorschläge; Jugendschutz-Titel gehören nie dorthin. */
    val titles: List<Title> by lazy { movies.filter { !it.adult }.map(::Title) + series.filter { !it.adult }.map(::Title) }

    /** Sendernummern der Fernbedienung: die Reihenfolge der Senderliste, ab 1. */
    val channelNumber: Map<String, Int> by lazy { channels.withIndex().associate { (i, c) -> c.key to i + 1 } }

    val channelByKey = channels.associateBy { it.key }
    val movieById = movies.associateBy { it.id }
    val seriesById = series.associateBy { it.id }

    val liveCategories = used(catalog.liveCategories, channels.flatMapTo(HashSet()) { it.categoryIds })
    val movieCategories = used(catalog.movieCategories, movies.flatMapTo(HashSet()) { it.categoryIds })
    val seriesCategories = used(catalog.seriesCategories, series.flatMapTo(HashSet()) { it.categoryIds })

    val isEmpty get() = channels.isEmpty() && movies.isEmpty() && series.isEmpty()

    private val channelIndex = channels.map { Names.searchable(it.name) }
    private val movieIndex = movies.map { Names.searchable(it.name) }
    private val seriesIndex = series.map { Names.searchable(it.name) }

    data class Hits(val channels: List<LiveChannel>, val movies: List<Movie>, val series: List<Series>) {
        val isEmpty get() = channels.isEmpty() && movies.isEmpty() && series.isEmpty()
    }

    fun search(query: String, limit: Int = 60): Hits {
        val words = Names.searchable(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return Hits(emptyList(), emptyList(), emptyList())
        fun <T> find(items: List<T>, index: List<String>): List<T> = index.indices
            .filter { i -> words.all { it in index[i] } }
            // Treffer am Wortanfang zuerst, danach kürzere Titel.
            .sortedWith(compareBy({ !index[it].startsWith(words[0]) }, { " ${words[0]}" !in " ${index[it]}" }, { index[it].length }))
            .take(limit).map { items[it] }
        return Hits(find(channels, channelIndex), find(movies, movieIndex), find(series, seriesIndex))
    }

    /** Gleichnamige Kategorien ("DE | Sport", "AT | Sport") müssen unterscheidbar bleiben. */
    private fun used(categories: List<Category>, ids: Set<String>): List<Category> {
        val visible = categories.filter { it.id in ids }
        val counts = visible.groupingBy { it.name.lowercase() }.eachCount()
        return visible.map { if (counts.getValue(it.name.lowercase()) > 1) it.copy(name = it.rawName.trim()) else it }
    }
}
