package app.meinplayer.autoprobe

import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class Event(val at: Long, val text: String) {
    val time: String get() = TIME.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
    private companion object { val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM. HH:mm:ss") }
}

/** Beobachtungen und Filmstelle. Liegt auf dem Handy, weil Android Auto die App jederzeit ganz beenden darf. */
class Store(context: Context, private val wall: () -> Long = System::currentTimeMillis) {
    private val prefs = context.getSharedPreferences("probe", Context.MODE_PRIVATE)
    var events by mutableStateOf(read()); private set
    var positionMs by mutableLongStateOf(prefs.getLong("position", 0)); private set

    fun log(text: String) {
        events = (events + Event(wall(), text.replace('\n', ' '))).takeLast(300)
        prefs.edit { putString("events", events.joinToString("\n") { "${it.at}\t${it.text}" }) }
    }
    fun savePosition(ms: Long) { positionMs = ms; prefs.edit { putLong("position", ms) } }
    fun clear() { events = emptyList(); prefs.edit { remove("events") } }

    private fun read() = prefs.getString("events", "").orEmpty().lines().mapNotNull { line ->
        val at = line.substringBefore('\t').toLongOrNull() ?: return@mapNotNull null
        Event(at, line.substringAfter('\t'))
    }

    /** Reiner Text ohne Ort, Tempo oder Kennungen; was im Auto zu sehen und zu hören war, weiss nur der Mensch. */
    fun report() = buildString {
        appendLine("MeinPlayer Auto Probe ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}")
        appendLine()
        if (events.isEmpty()) appendLine("Noch nichts beobachtet.")
        events.forEach { appendLine("${it.time}  ${it.text}") }
        appendLine()
        appendLine("Bitte selbst ergänzen:")
        appendLine("Bild auf der Anzeige im Auto gesehen (ja/nein):")
        appendLine("Ton aus den Lautsprechern im Auto gehört (ja/nein):")
        append("Links und rechts richtig (ja/nein):")
    }
}
