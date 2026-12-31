package app.meinplayer.data

import app.meinplayer.core.HomeLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Hält das [Spielbuch] und die Texte der Spielstände dazu. Vorerst nur im Speicher: Nach einem Neustart beginnt es leer. */
@Suppress("UNUSED_PARAMETER")
class SpielbuchStore(dir: File, log: (String) -> Unit) {
    /** Kennung dieses Geräts im Spielbuch. Sie gehört zur selben Datei: Geht das Buch verloren, zählt dieses Gerät als neues, und seine Zähler beginnen nicht unter altem Namen von vorn. */
    val me: String = UUID.randomUUID().toString().take(12)
    private val _book = MutableStateFlow(Spielbuch())
    val book: StateFlow<Spielbuch> = _book.asStateFlow()
    private val texts = ConcurrentHashMap<String, String>()

    /** Vor jedem Austausch: Spielstände ablegen und die gespielte Zeit eintragen. */
    @Volatile var before: () -> Unit = { }

    @Synchronized
    fun change(edit: (Spielbuch) -> Spielbuch) { _book.value = edit(_book.value) }

    /** @return die Prüfsumme (SHA-256), unter der [text] ihn wiederfindet */
    fun put(text: String): String = HomeLink.digest(text.toByteArray()).also { texts[it] = text }
    fun text(sha: String): String? = texts[sha]

    /** Ein neuer Zeitpunkt, jünger als der bekannte, auch wenn die Uhr eines Geräts falsch geht. */
    fun later(known: Long?): Long = maxOf(System.currentTimeMillis(), (known ?: 0) + 1)

    /** Geht mit, wenn Profile neue Kennungen bekommen oder verschwinden. */
    fun follow(user: UserStore, scope: CoroutineScope) { }
}
