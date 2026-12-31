package app.meinplayer.auto

import android.os.RemoteException
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.meinplayer.draht.Area
import app.meinplayer.draht.Channels
import app.meinplayer.draht.Episodes
import app.meinplayer.draht.Film
import app.meinplayer.draht.Home
import app.meinplayer.draht.Host
import app.meinplayer.draht.Rows
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Eine Seite und was darauf steht. [value] null und nicht [failed] = unterwegs. Beim Auffrischen bleibt das Alte stehen, bis das Neue da ist. */
class Slot<T : Any>(private val scope: CoroutineScope, private val io: CoroutineDispatcher, private val host: () -> Host?) {
    var value by mutableStateOf<T?>(null); private set
    var failed by mutableStateOf(false); private set
    private var job: Job? = null
    private var again: (Host.(T?) -> T)? = null
    var then: (T) -> Unit = { }

    /** @param keep das Bisherige stehen lassen  @param what bekommt, was gerade dasteht */
    fun load(keep: Boolean = false, repeat: Boolean = true, what: Host.(T?) -> T) {
        if (repeat) again = what
        if (!keep) value = null
        failed = false; job?.cancel()
        job = scope.launch {
            val from = host() ?: return@launch; val old = value
            val new = try { withContext(io) { from.what(old) } } catch (_: RemoteException) { null } catch (_: SecurityException) { null }
            if (new == null) failed = true else { value = new; then(new) }
        }
    }
    fun refresh() { again?.let { load(keep = value != null, what = it) } }
    fun clear() { job?.cancel(); value = null; failed = false; again = null }
}

/** Alles, was auf den Seiten zum Aussuchen steht. Kommt jedes Mal frisch von der Haupt-App, hier wird nichts aufbewahrt. */
class Lists(private val scope: CoroutineScope, private val io: CoroutineDispatcher, private val host: () -> Host?) {
    private fun <T : Any> slot() = Slot<T>(scope, io, host)
    val home = slot<Home>()
    var area by mutableStateOf(Area.SERIES); private set
    val rows = slot<Rows>()
    val movie = slot<Film>()
    val series = slot<Episodes>()
    val channels = slot<Channels>()
    /** In welche Gruppe zuletzt getippt wurde; sofort hervorgehoben, auch wenn die Sender noch unterwegs sind. */
    var group by mutableStateOf<String?>(null); private set
    /** Welche Staffel gewünscht ist, bis sie da ist. */
    var season by mutableStateOf<Int?>(null); private set
    private var onPhone = false

    init { series.then = { season = null } }

    fun home() = home.load(keep = true) { home() }
    fun rows(of: Area) { val same = of == area; area = of; rows.load(keep = same) { rows(of) } }
    fun movie(id: Int) = movie.load(keep = movie.value?.item?.key == "movie:$id") { movie(id) }
    /** @param phone nur, was auf dem Handy liegt; ohne Netz gilt das immer */
    fun open(id: Int, phone: Boolean) { onPhone = phone; if (series.value?.item?.key != "series:$id" || series.value?.phone != phone) series.clear(); series(id) }
    fun series(id: Int, season: Int = -1, from: Int = 0) {
        this.season = season.takeIf { it >= 0 }
        series.load(keep = series.value?.item?.key == "series:$id") { episodes(id, season, from, onPhone || home.value?.online == false) }
    }

    /** Beim Auffrischen kommen wieder so viele, wie schon dastanden: Sonst stünde man danach woanders. */
    fun channels(of: String? = group) {
        val same = of == group && channels.value != null; group = of
        channels.load(keep = same) { old ->
            var all = channels(of, 0)
            while (same && all.more && all.channels.size < (old?.channels?.size ?: 0)) all = all.with(channels(all.group, all.channels.size))
            all
        }
    }
    /** Die nächste Seite dazu. */
    fun moreChannels() { if (channels.value?.more == true) channels.load(keep = true, repeat = false) { old -> old!!.with(channels(old.group, old.channels.size)) } }
    private fun Channels.with(next: Channels) = copy(channels = (channels + next.channels).distinctBy { it.key }, more = next.more && next.channels.isNotEmpty(), text = next.text ?: text)

    /** Neues Profil: Von den alten Listen darf nichts stehen bleiben. */
    fun forget() { rows.clear(); movie.clear(); series.clear(); channels.clear(); group = null; season = null; pictures.evictAll() }

    // ---- Bilder ----

    private val pictures = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) { override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 }
    private val few = Semaphore(4)
    fun picture(key: String, width: Int): ImageBitmap? = pictures["$key $width"]
    suspend fun loadPicture(key: String, width: Int): ImageBitmap? = picture(key, width) ?: few.withPermit {
        val from = host() ?: return null
        val got = withContext(io) { try { from.picture(key, width)?.let { d -> android.os.ParcelFileDescriptor.AutoCloseInputStream(d).use { s -> s.readBytes() } }?.let { b -> android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size) } } catch (_: java.io.IOException) { null } catch (_: RemoteException) { null } catch (_: SecurityException) { null } }
        got?.asImageBitmap()?.also { pictures.put("$key $width", it) }
    }
}

/** „movie:55“ → 55 */
internal val String.number get() = substringAfter(':').toIntOrNull() ?: 0
