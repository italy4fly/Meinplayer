package app.meinplayer.data

import app.meinplayer.core.CategoryRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
enum class CastMode(val label: String, val description: String) {
    AUTO("Automatisch", "Direkt, und wenn das nicht klappt, über das Handy"),
    DIRECT("Direkt", "Der Fernseher holt den Stream selbst; das Handy darf aus sein"),
    PHONE("Über das Handy", "Hilft, wenn der Fernseher den Stream nicht direkt abspielt"),
}

@Serializable
data class Settings(
    val castMode: CastMode = CastMode.AUTO,
    val hideAdult: Boolean = true,
    val autoNext: Boolean = true,
)

@Serializable
data class Progress(
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    // Nur bei Folgen: genug, um ohne Netz "Weiterschauen" anzuzeigen und direkt zu starten.
    val seriesId: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val title: String? = null,
    val extension: String? = null,
) {
    val fraction: Float get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    val finished: Boolean get() = durationMs > 0 && positionMs >= durationMs * 0.94
}

@Serializable
data class UserData(
    val favorites: List<String> = emptyList(),
    val recentChannels: List<String> = emptyList(),
    val progress: Map<String, Progress> = emptyMap(),
    val rules: Map<String, CategoryRule> = emptyMap(),
    /** Vom Nutzer gewählte Qualität pro Sender (Stream-ID). */
    val variants: Map<String, Int> = emptyMap(),
    /** Aus "Weiterschauen" entfernte Serien mit Zeitpunkt; wer weiterschaut, sieht sie dort wieder. */
    val hiddenSeries: Map<Int, Long> = emptyMap(),
    val settings: Settings = Settings(),
)

object Keys {
    fun live(key: String) = "live:$key"
    fun movie(id: Int) = "movie:$id"
    fun series(id: Int) = "series:$id"
    fun episode(id: Int) = "episode:$id"
}

@OptIn(FlowPreview::class)
class UserStore(dir: File, scope: CoroutineScope) {
    private val file = File(dir, "user.json")
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val state = MutableStateFlow(read())
    val data: StateFlow<UserData> = state.asStateFlow()

    init {
        state.drop(1).debounce(400).onEach { withContext(Dispatchers.IO) { write(it) } }.launchIn(scope)
    }

    fun update(change: (UserData) -> UserData) = state.update(change)

    /** Sofort sichern – aufrufen, bevor das System den Prozess beenden könnte. */
    fun flush() = write(state.value)

    fun toggleFavorite(key: String) = update {
        it.copy(favorites = if (key in it.favorites) it.favorites - key else listOf(key) + it.favorites)
    }

    fun addRecent(channelKey: String) = update {
        it.copy(recentChannels = (listOf(channelKey) + (it.recentChannels - channelKey)).take(20))
    }

    fun saveProgress(key: String, progress: Progress) = update { d ->
        val all = d.progress + (key to progress)
        d.copy(progress = if (all.size <= 600) all else all.entries.sortedByDescending { it.value.updatedAt }.take(500).associate { it.toPair() })
    }

    fun clearProgress(key: String) = update { it.copy(progress = it.progress - key) }

    fun hideSeries(id: Int) = update { it.copy(hiddenSeries = it.hiddenSeries + (id to System.currentTimeMillis())) }

    fun settings(change: (Settings) -> Settings) = update { it.copy(settings = change(it.settings)) }

    private fun read(): UserData = try {
        json.decodeFromString(file.readText())
    } catch (_: Exception) {
        UserData()
    }

    @Synchronized
    private fun write(data: UserData) {
        try {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(json.encodeToString(data))
            tmp.renameTo(file)
        } catch (_: java.io.IOException) {
            // Speicher voll: Die App läuft weiter, nur ohne Merken.
        }
    }
}
