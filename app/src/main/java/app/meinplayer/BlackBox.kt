package app.meinplayer

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import app.meinplayer.core.replace
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.IdentityHashMap
import java.util.Locale

/**
 * Hält fest, woran die App zuletzt gescheitert ist. Die Berichte bleiben auf dem Gerät, bis jemand sie selbst teilt oder löscht.
 * @param known Benutzernamen, Passwörter und Server, die in keinem Bericht stehen dürfen
 */
class BlackBox(private val dir: File, private val known: () -> Collection<String> = { emptyList() }, private val clock: () -> Long = System::currentTimeMillis) {
    private val _any = MutableStateFlow(files().isNotEmpty())
    /** Gibt es etwas zu teilen? */
    val any: StateFlow<Boolean> = _any.asStateFlow()

    /** Derselbe Fehler im Halbsekundentakt würde sonst den einen verdrängen, auf den es ankommt. */
    private val seen = Collections.synchronizedSet(HashSet<String>())

    // Nach Zeit geordnet: Der Name beginnt mit den Millisekunden, und die sind noch lange gleich lang.
    private fun files(): List<File> = dir.listFiles { f -> f.name.endsWith(".txt") }.orEmpty().sortedByDescending { it.name }

    // ---- Aufschreiben ----

    private inner class Catcher(val next: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            // Was hier schiefgeht, darf den eigentlichen Absturz nicht verdecken.
            try { crashed(t.name, e) } catch (_: Throwable) { }
            next?.uncaughtException(t, e)
        }
    }

    /** Danach ist wieder der bisherige Zuständige dran, damit Android den Absturz wie gewohnt sieht. */
    fun install() {
        val now = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler(Catcher(if (now is Catcher) now.next else now))
    }

    internal fun crashed(thread: String, e: Throwable) = write(clock(), "Absturz in ${thread(thread)}\n${describe(e)}")

    /** Ein Nebenjob ist gescheitert, die App läuft weiter. */
    fun note(e: Throwable) {
        android.util.Log.w("MeinPlayer", "Nebenjob gescheitert: ${describe(e)}")
        val spot = generateSequence(e) { it.cause }.take(6).joinToString { it.javaClass.name + it.stackTrace.firstOrNull() }
        if (seen.size < 50 && seen.add(spot)) write(clock(), "Fehler im Hintergrund, die App lief weiter\n${describe(e)}")
    }

    /**
     * Für Jobs, deren Fehler niemand abfängt: Eine gescheiterte Nebensache beendet nicht den laufenden Film.
     * Ist aber der Speicher voll oder die App selbst kaputt, wäre Weiterlaufen schlimmer. Das bleibt ein Absturz.
     */
    val handler = CoroutineExceptionHandler { _, e ->
        if (e is Exception) note(e) else Thread.currentThread().let { it.uncaughtExceptionHandler?.uncaughtException(it, e) }
    }

    /** OkHttp benennt seine Fäden nach dem Server. */
    private fun thread(name: String) = if (name.startsWith("OkHttp")) "OkHttp" else Redaction.clean(name, known())

    /** Beim Kürzen kein Wort zerschneiden: Ein halbes Passwort erkennt niemand mehr als eines. */
    private fun message(s: String) = Redaction.clean(if (s.length <= 4_000) s else s.take(4_000).substringBeforeLast(' ', ""), known()).take(1_000)

    /** Die Zeilen eines Stapels bestehen nur aus Namen im Programm und bleiben, wie sie sind. Der Text eines Fehlers kann alles enthalten. */
    internal fun describe(e: Throwable): String = buildString {
        val done = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        fun add(t: Throwable, title: String, frames: Int) {
            if (done.size >= 8 || !done.add(t)) return
            append(title).append(t.javaClass.name)
            runCatching { t.message }.getOrNull()?.let { append(": ").append(message(it)) }
            append('\n')
            t.stackTrace.take(frames).forEach { append("    at ").append(it).append('\n') }
            if (t.stackTrace.size > frames) append("    … ${t.stackTrace.size - frames} weitere\n")
            t.suppressed.take(2).forEach { add(it, "Dazu: ", 8) }
            t.cause?.let { add(it, "Ursache: ", 30) }
        }
        add(e, "", 40)
    }

    @Synchronized
    private fun write(at: Long, text: String) {
        try {
            dir.mkdirs()
            val head = "MeinPlayer ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, ${BuildConfig.FLAVOR})\n" +
                "${SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.GERMANY).format(Date(at))}\n${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n"
            // Zwei Fehler in derselben Millisekunde überschreiben sich nicht.
            val file = generateSequence(0) { it + 1 }.map { File(dir, "$at-$it.txt") }.first { !it.exists() }
            val tmp = File(dir, "neu.tmp")
            tmp.outputStream().use { it.write((head + text.trimEnd() + "\n").toByteArray()); it.fd.sync() }
            tmp.replace(file)
            files().drop(KEEP).forEach { it.delete() }
            _any.value = true
        } catch (_: IOException) {
            // Speicher voll: Dann eben ohne Bericht.
        }
    }

    // ---- Was Android über frühere Enden weiss ----

    /** Abstürze im nativen Teil, Hänger und Speichermangel erlebt die App nicht selbst. Android erzählt beim nächsten Start davon. */
    fun review(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val ends = context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 16)
            val mark = File(dir, "gesehen")
            val last = runCatching { mark.readText().toLong() }.getOrDefault(0)
            val new = ends.filter { it.timestamp > last }.sortedBy { it.timestamp }
            if (new.isEmpty()) return
            // Zuerst merken: Scheitert die Auswertung an einem Eintrag, soll sie nicht bei jedem Start wieder scheitern.
            dir.mkdirs()
            mark.writeText(new.last().timestamp.toString())
            new.forEach { e -> title(e)?.let { write(e.timestamp, "$it\n${details(e)}") } }
        } catch (_: Exception) {
            // Manche Geräte antworten darauf nicht. Ein fehlender Bericht ist kein Grund, nicht zu starten.
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    @SuppressLint("SwitchIntDef")
    private fun title(e: ApplicationExitInfo): String? = when (e.reason) {
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "Absturz im nativen Teil"
        ApplicationExitInfo.REASON_ANR -> "Die App hat nicht mehr reagiert"
        // Im Hintergrund räumt Android ständig auf. Das ist kein Fehler und würde die echten Berichte verdrängen.
        ApplicationExitInfo.REASON_LOW_MEMORY -> "Android hat die App beendet: zu wenig Speicher".takeIf { e.importance < IMPORTANCE_CACHED }
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Android hat die App beendet: zu viel verbraucht"
        ApplicationExitInfo.REASON_OTHER -> "Android hat die App beendet: Speichergrenze".takeIf { "MemoryLimiter" in e.description.orEmpty() }
        else -> null
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun details(e: ApplicationExitInfo) = buildString {
        e.description?.let { append("Beschreibung: ").append(message(it)).append('\n') }
        append("Wichtigkeit ${e.importance}, Status ${e.status}, Speicher ${e.pss / 1024} MB (RSS ${e.rss / 1024} MB)\n")
        // Woran der Hauptfaden hing. Vom Rest des Protokolls nichts: Dort stehen Fäden, die nach Servern heissen.
        if (e.reason == ApplicationExitInfo.REASON_ANR) runCatching { e.traceInputStream?.bufferedReader()?.use { r -> mainThread(r.lineSequence().take(20_000)) } }.getOrNull()?.let(::append)
    }

    internal fun mainThread(lines: Sequence<String>): String =
        lines.dropWhile { !it.startsWith("\"main\"") }.drop(1).takeWhile { it.isNotBlank() }.map { it.trim() }.filter { FRAME.matches(it) }.take(40).joinToString("") { "    $it\n" }

    // ---- Teilen ----

    /** Alle Berichte, der neueste zuerst. Zu lange Texte nimmt Android beim Teilen nicht an, dann fehlt der Schluss. */
    fun text(): String {
        val secrets = known()
        // Beim Absturz waren die Zugänge vielleicht noch nicht gelesen, jetzt sind sie bekannt.
        return files().mapNotNull { f -> runCatching { f.readText() }.getOrNull() }.joinToString("\n----\n\n") { r ->
            r.lineSequence().joinToString("\n") { if (it.startsWith("    at ")) it else Redaction.hide(it, secrets) }
        }.let { if (it.length <= MAX_SHARED) it else it.take(MAX_SHARED).substringBeforeLast('\n') + "\n… gekürzt\n" }
    }

    @Synchronized
    fun clear() {
        files().forEach { it.delete() }
        seen.clear()
        _any.value = false
    }

    private companion object {
        const val KEEP = 5
        const val MAX_SHARED = 60_000
        val FRAME = Regex("""(?:at [\w.$<>-]+\([\w.$<>: -]*\)|native: #\d+ pc [0-9a-f]+ .*/lib[\w-]+\.so.*|- (?:waiting|locked|sleeping) [^"]*)""")
    }
}
