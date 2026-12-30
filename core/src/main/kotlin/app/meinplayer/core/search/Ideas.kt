package app.meinplayer.core.search

import app.meinplayer.core.Quality

enum class Kind(val label: String) { MOVIE("Filme"), SERIES("Serien"), CHANNEL("Sender") }

/** Was jemand meint, wenn er keinen Titel tippt. @param label so steht es in einem Vorschlag, und so findet die Suche es wieder */
internal sealed interface Idea {
    val label: String
    data class Of(val genre: Genre) : Idea { override val label get() = genre.label }
    data class Feels(val mood: Mood) : Idea { override val label get() = mood.label }
    data class Years(val ranges: List<IntRange>, override val label: String) : Idea
    data class Only(val kind: Kind) : Idea { override val label get() = kind.label }
    data class AtLeast(val quality: Quality) : Idea { override val label get() = quality.label }
    /** Höchstens so viele Minuten. Gilt nur für Filme, deren Länge bekannt ist. */
    data class Short(val minutes: Int) : Idea { override val label get() = if (minutes == SHORT) "Kurz" else "Unter $minutes Minuten" }
    data object New : Idea { override val label get() = "Neu" }
    data object Good : Idea { override val label get() = "Gut bewertet" }
}
internal const val SHORT = 95

/** Übersetzt einzelne Wörter und kurze Wendungen. Alles gefaltet. */
internal object Ideas {
    /** Verbindet nur. Ein Titel mit diesen Wörtern gewinnt dadurch, einer ohne sie verliert nichts. */
    val filler = "mit von vom aus und der die das den dem des ein eine einen einem einer im in am an zu zum zur fur auf the a of and was etwas jahre jahren jahr deutsch deutsche deutscher deutschen bitte mal so schauspieler schauspielerin regie regisseur"
        .split(' ').toSet()
    val people = setOf("mit", "von", "schauspieler", "schauspielerin", "regie", "regisseur")
    val without = setOf("ohne", "kein", "keine", "keinen")

    private fun decade(from: Int) = Idea.Years(listOf(from..from + 9), if (from < 2000) "${from % 100}er Jahre" else "${from}er Jahre")
    private val spelled = listOf("zwanziger", "dreissiger", "vierziger", "funfziger", "sechziger", "siebziger", "achtziger", "neunziger").withIndex().associate { (i, w) -> w to 1920 + i * 10 }

    private val known: Map<String, List<Idea>> = HashMap<String, List<Idea>>().apply {
        Genre.byName.forEach { (w, g) -> if (w != "war" && w != "trick") put(w, listOf(Idea.Of(g))) }
        Mood.entries.forEach { m -> m.words.forEach { put(it, listOf(Idea.Feels(m))) }; put(Words.joined(m.label), listOf(Idea.Feels(m))) }
        for (w in listOf("film", "filme", "filmen", "spielfilm", "spielfilme", "movie", "movies")) put(w, listOf(Idea.Only(Kind.MOVIE)))
        for (w in listOf("serie", "serien", "staffel", "staffeln")) put(w, listOf(Idea.Only(Kind.SERIES)))
        for (w in listOf("sender", "kanal", "kanale", "live tv", "fernsehsender")) put(w, listOf(Idea.Only(Kind.CHANNEL)))
        for (w in listOf("4k", "uhd", "ultra hd", "ultrahd")) put(w, listOf(Idea.AtLeast(Quality.UHD)))
        for (w in listOf("fhd", "full hd", "fullhd")) put(w, listOf(Idea.AtLeast(Quality.FHD)))
        put("hd", listOf(Idea.AtLeast(Quality.HD)))
        for (w in listOf("neu", "neue", "neuer", "neues", "neuen", "neueste", "neuesten", "neuste", "neusten", "neuheiten", "neu dabei", "aktuell", "aktuelle")) put(w, listOf(Idea.New))
        for (w in listOf("gut", "gute", "guter", "guten", "beste", "besten", "bester", "top", "gut bewertet", "hoch bewertet", "bestbewertet")) put(w, listOf(Idea.Good))
        for (w in listOf("kurz", "kurze", "kurzer", "kurzen")) put(w, listOf(Idea.Short(SHORT)))
    }

    /** Zum Vergleichen beim Tippen und Vertippen: nur ganze Wörter, keine Wendungen. */
    val words: List<String> = known.keys.filter { it.length >= 5 && ' ' !in it }.sorted()
    val phrases: List<String> = known.keys.sorted()

    private val year = Regex("(19|20)\\d\\d")
    private val tens = Regex("(?:(19|20))?(\\d0)(er|ern|ers|s)")

    /** Wie [of], auch wenn jemand „komoedie“ schreibt. */
    fun said(words: List<String>): List<Idea>? = of(words) ?: words.map(Words::pulledIn).takeIf { it != words }?.let(::of)

    /** @return alles davon muss zutreffen; null, wenn es nur Wörter sind */
    fun of(words: List<String>): List<Idea>? {
        val text = words.joinToString(" ")
        known[text]?.let { return it }
        if (words.size == 3 && words[0] == "unter" && words[2] in setOf("min", "minuten")) words[1].toIntOrNull()?.takeIf { it in 20..240 }?.let { return listOf(Idea.Short(it)) }
        if (words.size == 2 && words[1] in setOf("jahre", "jahren") && !year.matches(words[0])) return of(words.take(1))?.takeIf { it.singleOrNull() is Idea.Years }
        val w = words.singleOrNull() ?: return null
        if (year.matches(w)) return w.toInt().let { listOf(Idea.Years(listOf(it..it), w)) }
        tens.matchEntire(w)?.let { m ->
            val (century, ten) = m.destructured; val t = ten.toInt()
            return listOf(when {
                century.isNotEmpty() -> decade(century.toInt() * 100 + t)
                t >= 30 -> decade(1900 + t)
                // „20er“ kann beides heissen, und beides ist richtig.
                t == 20 -> Idea.Years(listOf(1920..1929, 2020..2029), "20er Jahre")
                else -> decade(2000 + t)
            })
        }
        (spelled[w] ?: spelled[w.removeSuffix("n")])?.let { return listOf(if (it == 1920) Idea.Years(listOf(1920..1929, 2020..2029), "20er Jahre") else decade(it)) }
        // „Krimiserie“ sagt zweierlei.
        for ((end, kind) in listOf("filme" to Kind.MOVIE, "filmen" to Kind.MOVIE, "film" to Kind.MOVIE, "serien" to Kind.SERIES, "serie" to Kind.SERIES))
            if (w.length > end.length + 2 && w.endsWith(end)) Genre.byName[w.dropLast(end.length)]?.let { return listOf(Idea.Of(it), Idea.Only(kind)) }
        // „etwas Lustiges“, „spannender“
        for (end in listOf("es", "er", "en", "em", "e", "s", "n")) if (w.length > end.length + 3 && w.endsWith(end)) known[w.dropLast(end.length)]
            // Ein „Krieger“ ist kein Krieg und ein „Musiker“ keine Musik.
            ?.takeIf { it[0] is Idea.Feels || it[0] is Idea.Of && end != "er" }?.let { return it }
        return null
    }

    /** Für Vorschläge: so sucht man es. */
    fun decades(from: Int) = decade(from)
}
