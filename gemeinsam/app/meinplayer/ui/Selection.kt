package app.meinplayer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import app.meinplayer.core.Title
import app.meinplayer.core.search.Filter
import app.meinplayer.core.search.Shelf
import app.meinplayer.core.search.Sort
import app.meinplayer.data.Library
import app.meinplayer.data.UserData
import java.lang.ref.WeakReference

/** Wie eine Suche oder eine Liste eingegrenzt und geordnet sein soll. */
@Immutable
data class Selection(val filter: Filter = Filter(), val sort: Sort = Sort.BEST)

/** Filter und Sortierung über einer Liste. Wo es die neue Suche nicht gibt, gibt es auch das nicht. */
interface Sieve {
    /** Nummern der Titel in der gewünschten Reihenfolge; null = nichts eingegrenzt, die Liste bleibt wie immer. */
    val ids: List<Int>?
    /** Ändert sich, sobald [ids] zu einem anderen Wunsch gehören: Dann beginnt die Liste wieder oben. */
    val mark: String
    /** Ein Satz zu Filmen, die nur fehlen, weil niemand ihr Genre nennt; steht unter dem letzten. */
    val missing: String?
    /** Die Kategorien und daneben der Knopf, darunter, was gerade eingegrenzt ist. */
    @Composable fun Top(categories: @Composable () -> Unit)
    /** Statt der Liste, wenn nichts übrig bleibt: Es gibt immer einen Weg hinaus. */
    @Composable fun Nothing()
}

/** Eine Themenreihe, so wie sie jetzt gezeigt werden darf. */
class ThemeRow(val id: String, val title: String, val note: String, val titles: List<Title>)

/** Die Themenreihen eines Tages. */
class Themes(library: Library, val day: Long, private val all: List<Shelf>) {
    private val library = WeakReference(library)
    fun fits(library: Library, day: Long) = this.library.get() === library && this.day == day

    /** Gezeigt wird nur, was in dieser Bibliothek steht: Wird einem Kind gerade etwas entzogen, verschwindet es sofort und nicht erst mit den nächsten Reihen. */
    fun rows(library: Library, user: UserData): List<ThemeRow> = all.mapNotNull { s ->
        val titles = s.hits.mapNotNull { h -> h.movie?.let { library.movieById[it.id] }?.let(::Title) ?: h.series?.let { library.seriesById[it.id] }?.let(::Title) }.filter { it.key !in user.dismissed }
        if (titles.size < 4) null else ThemeRow(s.id, s.title, s.note, titles)
    }
}
