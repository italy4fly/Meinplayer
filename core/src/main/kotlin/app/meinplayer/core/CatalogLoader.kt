package app.meinplayer.core

/** Lädt alles vom Anbieter und behält nur, was die Filter durchlassen. */
class CatalogLoader(private val api: XtreamApi, private val now: () -> Long = System::currentTimeMillis) {

    data class Result(val catalog: Catalog, val warnings: List<String>)

    /**
     * @param rules Ausnahmen des Nutzers, Schlüssel siehe [ruleKey]
     * @param previous wird für Teile weiterverwendet, die der Server gerade nicht liefert
     */
    suspend fun load(rules: Map<String, CategoryRule>, previous: Catalog?, onStep: (String) -> Unit): Result {
        val warnings = mutableListOf<String>()

        onStep("Sender werden geladen …")
        val liveCats = api.categories(ContentType.LIVE)
        val channels = ChannelGrouping.group(
            counted(liveCats, previous?.liveCategories, previous?.channels) { seen -> api.live(seen(acceptor(liveCats, rules, ContentType.LIVE))) },
        ).sortedBy { it.number }

        suspend fun <T> optional(label: String, fallback: T, block: suspend () -> T): T = try {
            block()
        } catch (e: XtreamException) {
            warnings += "$label: ${e.message}"
            fallback
        }

        onStep("Filme werden geladen …")
        val (movieCats, movies) = optional("Filme", previous?.movieCategories.orEmpty() to previous?.movies.orEmpty()) {
            val cats = api.categories(ContentType.MOVIE)
            cats to counted(cats, previous?.movieCategories, previous?.movies) { seen -> api.movies(seen(acceptor(cats, rules, ContentType.MOVIE))) }.distinctBy { it.id }
        }

        onStep("Serien werden geladen …")
        val (seriesCats, series) = optional("Serien", previous?.seriesCategories.orEmpty() to previous?.series.orEmpty()) {
            val cats = api.categories(ContentType.SERIES)
            cats to counted(cats, previous?.seriesCategories, previous?.series) { seen -> api.series(seen(acceptor(cats, rules, ContentType.SERIES))) }.distinctBy { it.id }
        }

        // Jugendschutz: Inhalte erben die Einstufung ihrer Kategorie.
        val adultLive = liveCats.adultIds()
        val adultMovies = movieCats.adultIds()
        val adultSeries = seriesCats.adultIds()
        return Result(
            Catalog(
                liveCategories = liveCats, movieCategories = movieCats, seriesCategories = seriesCats,
                channels = channels.map { if (!it.adult && it.categoryIds.any(adultLive::contains)) it.copy(adult = true) else it },
                movies = movies.map { if (!it.adult && it.categoryIds.any(adultMovies::contains)) it.copy(adult = true) else it },
                series = series.map { if (!it.adult && it.categoryIds.any(adultSeries::contains)) it.copy(adult = true) else it },
                loadedAt = now(), complete = warnings.isEmpty(),
            ),
            warnings,
        )
    }

    /**
     * Hat der Anbieter gerade Mühe, antwortet er manchmal mit einer leeren Liste statt mit einem Fehler.
     * Die würde alles bisher Geladene löschen. Gezählt wird vor dem Filtern: Wer selbst alles ausblendet, bekommt auch nichts zu sehen.
     */
    private suspend fun <T> counted(
        categories: List<Category>, oldCategories: List<Category>?, old: List<*>?, block: suspend (seen: (Accept) -> Accept) -> List<T>,
    ): List<T> {
        if (categories.isEmpty() && !oldCategories.isNullOrEmpty()) throw empty()
        var count = 0
        val list = block { accept -> { name, ids -> count++; accept(name, ids) } }
        if (count == 0 && !old.isNullOrEmpty()) throw empty()
        return list
    }

    private fun empty() = XtreamException(XtreamException.Kind.FORMAT, "Der Anbieter hat gerade eine leere Liste geschickt.")

    private fun List<Category>.adultIds() = filter { it.adult }.map { it.id }.toSet()

    private fun acceptor(categories: List<Category>, rules: Map<String, CategoryRule>, type: ContentType): Accept {
        val byId = categories.associateBy { it.id }
        return { name, ids ->
            if (ids.isEmpty()) GermanFilter.accepts(name, null, CategoryRule.AUTO, type)
            else ids.any { id -> GermanFilter.accepts(name, byId[id], rules[ruleKey(type, id)] ?: CategoryRule.AUTO, type) }
        }
    }

    companion object {
        fun ruleKey(type: ContentType, categoryId: String) = "${type.name}:$categoryId"
    }
}

private typealias Accept = (String, List<String>) -> Boolean
