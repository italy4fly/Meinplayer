package app.meinplayer.auto

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal const val ANDROID_AUTO = "com.google.android.projection.gearhead"

data class Event(val at: Long, val text: String) {
    val time: String get() = TIME.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
    private companion object { val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM. HH:mm:ss") }
}

/** Beobachtungen für den Bericht, nie mit einem Titel oder Sender, und die Bildgrösse. Liegt auf dem Handy, weil Android Auto die App jederzeit ganz beenden darf. */
class Store(private val context: Context, private val wall: () -> Long = System::currentTimeMillis) {
    private val prefs = context.getSharedPreferences("auto", Context.MODE_PRIVATE)
    var events by mutableStateOf(read()); private set
    var fill: Boolean get() = prefs.getBoolean("fill", false); set(value) = prefs.edit { putBoolean("fill", value) }

    fun log(text: String) {
        events = (events + Event(wall(), text.replace('\n', ' '))).takeLast(300)
        prefs.edit { putString("events", events.joinToString("\n") { "${it.at}\t${it.text}" }) }
    }
    fun clear() { events = emptyList(); prefs.edit { remove("events") } }

    private fun read() = prefs.getString("events", "").orEmpty().lines().mapNotNull { line ->
        val at = line.substringBefore('\t').toLongOrNull() ?: return@mapNotNull null
        Event(at, line.substringAfter('\t'))
    }

    /** Ob eine App gelistet wird, hängt stark von der Version von Android Auto ab. */
    private fun androidAuto() = try { context.packageManager.getPackageInfo(ANDROID_AUTO, 0).versionName } catch (_: PackageManager.NameNotFoundException) { null } ?: "nicht gefunden"

    /** Reiner Text ohne Titel, Sender, Ort, Tempo oder Kennungen. */
    fun report() = buildString {
        appendLine("MeinPlayer Auto ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, Android Auto ${androidAuto()}")
        appendLine()
        if (events.isEmpty()) appendLine("Noch nichts beobachtet.")
        events.forEach { appendLine("${it.time}  ${it.text}") }
    }
}
