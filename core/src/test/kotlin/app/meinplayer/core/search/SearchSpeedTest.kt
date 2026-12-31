package app.meinplayer.core.search

import app.meinplayer.core.LiveChannel
import app.meinplayer.core.LiveVariant
import app.meinplayer.core.Movie
import app.meinplayer.core.Quality
import app.meinplayer.core.Series
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.system.measureNanoTime

/** So gross wie die grössten Kataloge. Die Grenzen sind weit gesteckt, damit ein beschäftigter Rechner nichts vortäuscht; gemessen wird, was in der Ausgabe steht. */
class SearchSpeedTest {
    private val r = Random(7)
    private val parts = "ba be bi bo da de di do fa fe fi ga ge gi ha he hi ka ke ki la le li lo ma me mi mo na ne ni pa pe ra re ri ro sa se si so ta te ti to wa we wi za ze zu schu stra bru kla gro ber den gen ler mann stein wald burg feld haus nacht licht mond tod blut krieg".split(' ')
    private fun word() = (0..1 + r.nextInt(3)).joinToString("") { parts[r.nextInt(parts.size)] }.replaceFirstChar(Char::uppercase)
    private val words = List(28_000) { word() }; private val people = List(30_000) { word() + " " + word() }
    private fun <T> any(l: List<T>) = l[(r.nextDouble() * r.nextDouble() * l.size).toInt()]
    private fun title() = listOf("Der ", "Die ", "Das ", "", "", "").let { it[r.nextInt(6)] } + List(1 + r.nextInt(4)) { any(words) }.joinToString(if (r.nextInt(5) == 0) " und " else " ")
    private val genres = listOf("Drama", "Komödie", "Action, Thriller", "Science-Fiction", "Western", "Krimi, Drama", "Familie, Animation", "Horror", null, null, null)

    private fun content(): Content {
        val movies = Shop.movies + List(40_000 - Shop.movies.size) { Movie(1000 + it, title(), null, 4 + r.nextInt(55) / 10.0, 1950 + r.nextInt(75), Shop.NOW - it * 20_000L, listOf("${20 + it % 9}"), "mkv", false, genres[r.nextInt(genres.size)], if (it % 9 == 0) Quality.UHD else null) }
        val series = Shop.series + List(6_000 - Shop.series.size) { Series(100 + it, title(), null, 7.0, 1990 + r.nextInt(35), Shop.NOW - it * 90_000L, listOf("40"), genres[r.nextInt(genres.size)], List(60) { any(words) }.joinToString(" "), cast = List(5) { any(people) }.joinToString()) }
        val channels = Shop.channels + List(1_500 - Shop.channels.size) { LiveChannel("k$it", word() + " TV", null, 100 + it, listOf("1"), listOf(LiveVariant(1000 + it, "x", Quality.HD))) }
        val facts = Shop.facts + movies.drop(1000).take(14_900).map { Fact("movie:${it.id}", Fact.name(it.name), 1, "Drama", List(6) { any(people) }, listOf(any(people)), 5400) }.associateBy { it.id }
        return Content(channels, movies, series, Shop::categories, facts, null, Shop.NOW)
    }
    private fun used(): Long { repeat(4) { System.gc(); Thread.sleep(60) }; return Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() } }

    @Test fun `ein ganzer Katalog, jeder Buchstabe sofort beantwortet`() {
        val content = content()
        SearchIndex.of(content) // Warmlaufen
        val before = used(); var index: SearchIndex? = null
        val build = List(3) { index = null; measureNanoTime { index = SearchIndex.of(content) } / 1e6 }.min()
        val memory = used() - before; val i = index!!
        println("Aufbau: ${build.toInt()} ms, Speicher: ${memory / 1_000_000.0} MB, ${i.size} Titel, ${i.t.titles.words.size} Titelwörter, ${i.people} Personen")
        // Das Nachschlagen darf die Suche nicht spürbar später öffnen. Die Titel hier sind erfunden, darum fällt bei jedem jeder Versuch an.
        val looked = Content(content.channels, content.movies.map { it.copy(genre = null) }, content.series, content.categories, emptyMap(), null, content.now, GenreDirectory(java.io.File("../app/src/verzeichnis/assets/filme.bin").readBytes()))
        val plain = Content(looked.channels, looked.movies, looked.series, looked.categories, emptyMap(), null, looked.now); SearchIndex.of(looked)
        val extra = List(4) { measureNanoTime { SearchIndex.of(looked) } / 1e6 }.min() - List(4) { measureNanoTime { SearchIndex.of(plain) } / 1e6 }.min()
        println("Nachschlagen: ${extra.toInt()} ms für ${looked.movies.size} Filme"); assertTrue("Nachschlagen $extra ms", extra < 1_500)
        val typed = listOf("harry potter askaban", "hary poter", "krimi 90er", "lustig mit herbig", "schuhdesmanitu", "wehrwolfmondnacht", "neu 4k", "der grosse krieg", "michael her", "science fiction serien 2010er", "die sagenhafte reise zum mond", "qwertzuiop asdf")
        for (warm in 1..3) for (t in typed) for (n in 1..t.length) i.search(t.take(n))
        val all = ArrayList<Pair<Double, String>>(); val full = ArrayList<Pair<Double, String>>()
        for (t in typed) for (n in 1..t.length) { val q = t.take(n); all += List(3) { measureNanoTime { i.search(q).hits() } / 1e6 }.sorted()[1] to q; full += List(3) { measureNanoTime { i.search(q).let { f -> f.view(); i.complete(f) } } / 1e6 }.sorted()[1] to q }
        fun report(what: String, l: List<Pair<Double, String>>) = l.sortedBy { it.first }.let { s -> println("$what: Mitte ${"%.1f".format(s[s.size / 2].first)} ms, 95 % unter ${"%.1f".format(s[s.size * 95 / 100].first)} ms, langsamste ${s.takeLast(4).joinToString { "%.1f „%s“".format(it.first, it.second) }}"); s[s.size * 95 / 100].first }
        val fast = report("Suche", all); val whole = report("Suche mit Filtern und Vorschlägen", full)
        val view = List(5) { measureNanoTime { i.everything.view(Filter(genres = setOf(Genre.DRAMA)), Sort.YEAR) } / 1e6 }.min(); val az = List(3) { measureNanoTime { i.everything.view(sort = Sort.NAME) } / 1e6 }.min(); val rows = List(3) { measureNanoTime { Shelves.of(i, 20_000L + it) } / 1e6 }.min()
        println("Filter über alles: ${view.toInt()} ms, A bis Z über alles: ${az.toInt()} ms, Reihen: ${rows.toInt()} ms")
        assertEquals("Harry Potter und der Gefangene von Askaban", i.search("hary poter askabn").hits(1).single().name)
        assertTrue("Suche $fast ms", fast < 150); assertTrue("Alles zusammen $whole ms", whole < 400); assertTrue("Aufbau $build ms", build < 6_000); assertTrue("$memory", memory < 40_000_000)
        // Wer weitertippt, wartet nicht auf die alte Antwort.
        class Enough : RuntimeException()
        var calls = 0; runCatching { i.search("hary poter") { calls++ } }; assertTrue("Nur $calls Gelegenheiten zum Abbrechen", calls > 20)
        assertTrue(runCatching { SearchIndex.of(content) { if (calls-- < 0) throw Enough() } }.exceptionOrNull() is Enough)
    }
}
