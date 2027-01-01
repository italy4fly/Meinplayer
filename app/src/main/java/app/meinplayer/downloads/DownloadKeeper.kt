package app.meinplayer.downloads

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import app.meinplayer.MainActivity
import app.meinplayer.R
import app.meinplayer.data.UserStore
import app.meinplayer.data.guarded
import app.meinplayer.graph
import app.meinplayer.playback.episodeName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Hält die App am Leben, solange geladen wird.
 * Ab Android 14 mit einem Auftrag, den jemand selbst gegeben hat (UIDT): ohne Zeitlimit, Android startet ihn nach einem Unterbruch von selbst neu, auch nach dem Einschalten.
 * Ein Vordergrunddienst dürfte ab Android 15 nur noch sechs Stunden am Tag laufen; bis Android 13 gibt es dagegen nur ihn.
 * Beide lassen sich aus dem Hintergrund nicht immer starten. Darum steht daneben immer ein gewöhnlicher Auftrag bereit: Er kommt, sobald Netz da ist, darf aber nur ein paar Minuten bleiben.
 */
@SuppressLint("MissingPermission") // Die Berechtigungen stehen in src/downloads und kommen erst mit „-Pdownloads“ dazu. Ohne sie entsteht diese Klasse nie.
class DownloadKeeper(private val context: Context, private val downloads: Downloads, private val user: UserStore, private val scope: CoroutineScope, private val visible: () -> Boolean) {
    private val jobs = context.getSystemService(JobScheduler::class.java)
    /** Wovon seit dem Beginn noch zu berichten ist. */
    private var open = emptySet<String>()

    init {
        downloads.awake = { visible() || DownloadJob.running != null || DownloadService.running }
        scope.launch { combine(downloads.need, downloads.book.map { it.wifiOnly }.distinctUntilChanged()) { n, _ -> n }.collect { guarded { tend(); report(it) } } }
    }

    /** Die App ist zu sehen: Jetzt lässt sich anmelden, was aus dem Hintergrund verboten war. */
    fun opened() { downloads.again(); NotificationManagerCompat.from(context).cancel(REPORT); tend(fresh = true) }

    /** Die App ist weg. Dem Auftrag bleibt ein Moment zum Anlaufen, sonst ruht der Download bis dahin. */
    fun left() { scope.launch { delay(3_000); downloads.poke() } }

    /** @param fresh jemand hat die App eben geöffnet */
    internal fun tend(fresh: Boolean = false) {
        val n = downloads.need.value
        if (n == Need.NONE) return jobs.cancel(SPARE)
        val wifiOnly = downloads.book.value.wifiOnly
        // Der lange Auftrag wartet selbst auf das passende Netz. Darum gleich anmelden, auch unterwegs: Wer zu Hause ankommt, öffnet die App nicht extra.
        val ok = if (Build.VERSION.SDK_INT >= 34) long(wifiOnly, fresh) else n != Need.WORK || serve()
        spare(wifiOnly, soon = !ok && n == Need.WORK)
    }

    /** @return false, wenn Android es gerade nicht erlaubt */
    @RequiresApi(34)
    private fun long(wifiOnly: Boolean, fresh: Boolean): Boolean {
        val wanted = network(wifiOnly)
        if (DownloadJob.running?.let { it.initiated && it.wifiOnly == wifiOnly } == true) return true
        // Nach ein paar Fehlschlägen lässt Android den bereitliegenden Auftrag stundenlang ruhen. Ein neuer beginnt ohne Aufschub: Sonst stünde alles, sobald die App wieder weg ist.
        val there = jobs.getPendingJob(LONG)?.requiredNetwork == wanted
        if (there && !fresh) return true
        val left = downloads.all.value.filter { it.state != Downloads.State.DONE && it.state != Downloads.State.FAILED }.sumOf { ((it.total ?: it.item.atLeast) - it.have).coerceAtLeast(0) }
        val job = JobInfo.Builder(LONG, ComponentName(context, DownloadJob::class.java)).setUserInitiated(true).setRequiredNetwork(wanted).setPersisted(true)
            .setEstimatedNetworkBytes(left, 0).setBackoffCriteria(5 * 60_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL).build()
        return try { jobs.schedule(job) == JobScheduler.RESULT_SUCCESS || there } catch (_: RuntimeException) { there }
    }

    private fun serve(): Boolean {
        if (DownloadService.running) return true
        return try { context.startForegroundService(Intent(context, DownloadService::class.java)); true } catch (_: IllegalStateException) { false }
    }

    private fun spare(wifiOnly: Boolean, soon: Boolean) {
        // Ein neuer Auftrag mit derselben Nummer bricht den laufenden ab. Der meldet seinen Nachfolger am Ende selbst an.
        if (DownloadJob.running?.initiated == false) return
        val type = if (wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_NOT_ROAMING
        val wait = if (soon) 0 else SPARE_MS
        @Suppress("DEPRECATION")
        jobs.getPendingJob(SPARE)?.let { if (it.networkType == type && it.minLatencyMillis <= wait) return }
        try { jobs.schedule(JobInfo.Builder(SPARE, ComponentName(context, DownloadJob::class.java)).setRequiredNetworkType(type).setPersisted(true).setMinimumLatency(wait).build()) } catch (_: RuntimeException) { }
    }
    /** Der gewöhnliche Auftrag ist um: den nächsten bereitlegen. */
    internal fun spare() { jobs.cancel(SPARE); if (downloads.need.value != Need.NONE) spare(downloads.book.value.wifiOnly, false) }

    private fun network(wifiOnly: Boolean) = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).apply {
        // Mit einem VPN fände sich sonst nie ein passendes Netz.
        removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        if (wifiOnly) { addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED); addTransportType(NetworkCapabilities.TRANSPORT_WIFI); addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET) }
        else if (Build.VERSION.SDK_INT >= 28) addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)
    }.build()

    // ---- Benachrichtigungen ----

    /** Was auf dem Sperrbildschirm und vor einem Kind steht: der Titel nur, wenn das Profil ihn auch in der App sieht. */
    private fun name(e: Downloads.Entry) = e.item.takeIf { !it.adult && downloads.list.value.any { l -> l.item.id == it.id } }?.let { d -> d.title + (d.episode?.let { " · ${episodeName(it.season, it.number)}" } ?: "") }

    private fun builder(title: String, text: String?): NotificationCompat.Builder {
        NotificationManagerCompat.from(context).createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        val app = PendingIntent.getActivity(context, PROGRESS, Intent(context, MainActivity::class.java).putExtra(OPEN, true), PendingIntent.FLAG_IMMUTABLE)
        fun plain(title: String, text: String?) = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_down).setContentTitle(title).setContentText(text)
        return plain(title, text).setContentIntent(app).setSilent(true).setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_PROGRESS).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(plain("Downloads", null).build())
    }

    private fun button(what: String, id: String? = null) = PendingIntent.getBroadcast(context, what.hashCode(), Intent(context, DownloadButtons::class.java).setAction(what).putExtra(DownloadButtons.WHICH, id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    internal fun progress(): Notification {
        val all = downloads.all.value.filter { it.state == Downloads.State.RUNNING || it.state == Downloads.State.WAITING || it.state == Downloads.State.PAUSED && it.item.stage == Stage.OPEN }
        val e = all.firstOrNull { it.state == Downloads.State.RUNNING } ?: all.firstOrNull()
        val size = e?.total?.let { "${size(e.have)} von ${size(it)}" } ?: e?.have?.takeIf { it > 0 }?.let(::size)
        val text = listOfNotNull(if (e?.state == Downloads.State.RUNNING) size ?: "Beginnt gleich" else e?.why ?: "Beginnt gleich", (all.size - 1).takeIf { it > 0 }?.let { "noch $it weitere" + if (it == 1) "r" else "" }).joinToString(" · ")
        return builder(e?.let(::name) ?: "Ein Download", text).setOngoing(true).setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).apply {
            if (e?.state == Downloads.State.RUNNING) setProgress(1000, (e.fraction * 1000).toInt(), e.total == null)
            // Was auf dem Gerät eines Kindes liegt, bestimmen die Eltern, auch hier.
            if (e != null && !user.active.child) { addAction(R.drawable.ic_pause, "Pause", button(DownloadButtons.PAUSE)); addAction(R.drawable.ic_close, "Abbrechen", button(DownloadButtons.CANCEL, e.item.id)) }
        }.build()
    }

    @SuppressLint("NotificationPermission") // Ohne Erlaubnis zeigt Android sie einfach nicht. Geladen wird trotzdem.
    internal fun show(id: Int, n: Notification) = NotificationManagerCompat.from(context).notify(id, n)

    /** Am Ende eine einzige leise Meldung, und nur, wenn niemand die App vor sich hat. */
    private fun report(n: Need) {
        val all = downloads.all.value
        if (n != Need.NONE) { NotificationManagerCompat.from(context).cancel(REPORT); open = open + all.filter { it.item.stage == Stage.OPEN }.map { it.item.id }; return }
        val mine = all.filter { it.item.id in open }
        open = emptySet()
        if (visible() || mine.isEmpty()) return
        val paused = mine.any { it.item.stage == Stage.PAUSED }
        val failed = mine.filter { it.state == Downloads.State.FAILED }; val done = mine.filter { it.state == Downloads.State.DONE }
        val one = mine.singleOrNull()?.let(::name)
        val title = when { paused -> "Downloads angehalten"; done.isEmpty() -> if (failed.size == 1) "Ein Download hat nicht geklappt" else "Downloads haben nicht geklappt"; mine.size == 1 -> "Fertig geladen"; failed.isEmpty() -> "${done.size} Downloads sind fertig"; else -> "${done.size} von ${mine.size} Downloads sind fertig" }
        show(REPORT, builder(title, one).setAutoCancel(true).apply { if (paused && !user.active.child) addAction(R.drawable.ic_play, "Weiter", button(DownloadButtons.RESUME)) }.build())
    }

    /** Solange geladen wird: höchstens alle zwei Sekunden etwas Neues, sonst verwirft Android es. */
    internal suspend fun keepShowing(show: (Notification) -> Unit) { downloads.all.collect { show(progress()); delay(2_000) } }

    companion object {
        internal const val LONG = 4720
        internal const val SPARE = 4721
        internal const val PROGRESS = 4722
        internal const val REPORT = 4723
        private const val CHANNEL = "downloads"
        /** Wer die Meldung antippt, will die Downloads sehen. */
        const val OPEN = "downloads"
        /** So lange nach dem letzten Blick schaut der gewöhnliche Auftrag nach, ob noch jemand lädt. */
        internal const val SPARE_MS = 15 * 60_000L

        fun size(bytes: Long): String = if (bytes < 1_000_000_000) "${(bytes / 1_000_000).coerceAtLeast(if (bytes > 0) 1 else 0)} MB" else String.format(Locale.GERMAN, "%.1f GB", bytes / 1e9)
    }
}

/** Beide Aufträge landen hier: der lange, den jemand bestellt hat, und der gewöhnliche, der nur nachschaut. */
class DownloadJob : JobService() {
    private var watch: Job? = null
    /** Beide Aufträge teilen sich diese eine Klasse und dasselbe Objekt. Nur dieser hier zählt gerade. */
    private var current: JobParameters? = null
    internal var initiated = false
        private set
    internal var wifiOnly = true
        private set

    override fun onStartJob(params: JobParameters): Boolean {
        val graph = graph
        val d = graph.downloads; val keeper = graph.keeper
        if (d == null || keeper == null || d.need.value == Need.NONE) return false
        val long = params.jobId == DownloadKeeper.LONG
        // Es lädt schon jemand: Dann genügt es, später wieder nachzusehen.
        if (!long && (running != null || DownloadService.running)) { graph.scope.launch { keeper.spare() }; return false }
        watch?.cancel()
        val before = current; current = params
        running = this; initiated = long; wifiOnly = d.book.value.wifiOnly
        if (long && Build.VERSION.SDK_INT >= 34) setNotification(params, DownloadKeeper.PROGRESS, keeper.progress(), JOB_END_NOTIFICATION_POLICY_REMOVE)
        // Der lange löst den gewöhnlichen ab. Bliebe der angemeldet, liefe seine Zeit ab und risse den langen mit.
        if (before != null && before.jobId != params.jobId) { jobFinished(before, false); keeper.spare() }
        // Ohne Katalog weiss niemand, ob hinter der Nummer noch derselbe Film steckt.
        if (graph.repository.catalog.value == null) graph.repository.refreshIfStale()
        d.again()
        keeper.tend()
        watch = graph.scope.launch {
            if (long) launch { keeper.keepShowing { keeper.show(DownloadKeeper.PROGRESS, it) } }
            d.need.collectLatest { n ->
                if (n == Need.WORK) return@collectLatest
                // Fehlt nur das Netz, beendet Android den Auftrag selbst und startet ihn ohne Aufschub neu, sobald es wieder da ist.
                delay(if (n == Need.LATER) 60_000 else 2_000)
                over()
                jobFinished(params, long && n != Need.NONE)
                if (!long) keeper.spare()
            }
        }
        return true
    }

    private fun over() { if (running === this) running = null; current = null; val w = watch; watch = null; w?.cancel() }

    override fun onStopJob(params: JobParameters): Boolean {
        // Ein abgelöster Auftrag geht den laufenden nichts an.
        if (current?.jobId != params.jobId) return false
        val long = initiated
        over()
        graph.downloads?.poke()
        // In den Systemeinstellungen beendet: Dann soll es nicht von selbst wieder anfangen.
        if (long && Build.VERSION.SDK_INT >= 31 && params.stopReason == JobParameters.STOP_REASON_USER) { graph.downloads?.pauseAll(); return false }
        return graph.downloads?.need?.value != Need.NONE
    }

    override fun onDestroy() { over(); super.onDestroy() }

    internal companion object { var running: DownloadJob? = null }
}

/** Bis Android 13. */
@SuppressLint("ForegroundServiceType") // Steht in src/downloads.
class DownloadService : Service() {
    private var watch: Job? = null
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val keeper = graph.keeper; val d = graph.downloads
        // Android verlangt die Meldung nach jedem Start, auch wenn es gleich wieder vorbei ist.
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        if (keeper == null || d == null) { stopSelf(); return START_NOT_STICKY }
        try { ServiceCompat.startForeground(this, DownloadKeeper.PROGRESS, keeper.progress(), type) } catch (_: IllegalStateException) { stopSelf(); return START_NOT_STICKY }
        running = true
        d.again()
        if (watch?.isActive != true) watch = graph.scope.launch {
            launch { keeper.keepShowing { keeper.show(DownloadKeeper.PROGRESS, it) } }
            d.need.collectLatest { n ->
                awake(n == Need.WORK)
                when (n) {
                    // Der Zugang ist belegt oder der Server weg: dableiben, denn neu starten dürfte der Dienst aus dem Hintergrund nicht.
                    Need.WORK, Need.SOON -> Unit
                    Need.LATER -> { delay(60_000); stopSelf() }
                    Need.NONE -> { delay(1_000); stopSelf() }
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Sonst schläft das Gerät mitten im Laden ein und drosselt das WLAN. */
    @SuppressLint("WakelockTimeout")
    private fun awake(on: Boolean) {
        if (!on) { wake?.takeIf { it.isHeld }?.release(); wifi?.takeIf { it.isHeld }?.release(); wake = null; wifi = null; return }
        if (wake != null) return
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MeinPlayer:download").apply { acquire() }
        @Suppress("DEPRECATION")
        wifi = applicationContext.getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "MeinPlayer:download").apply { acquire() }
    }

    override fun onDestroy() {
        running = false; graph.downloads?.poke(); watch?.cancel(); awake(false)
        // Eine letzte Meldung kann das Ende überholt haben. Sie liesse sich nicht einmal wegwischen.
        NotificationManagerCompat.from(this).cancel(DownloadKeeper.PROGRESS)
        // Kam gerade noch etwas dazu, hielt es diesen Dienst für lebendig und hat keinen neuen bestellt.
        graph.keeper?.tend()
        super.onDestroy()
    }

    internal companion object { var running = false }
}

/** Die Knöpfe in der Benachrichtigung. */
class DownloadButtons : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val graph = context.graph
        val d = graph.downloads ?: return
        if (graph.user.active.child) return
        when (intent.action) {
            PAUSE -> d.pauseAll()
            RESUME -> { d.resumeAll(); NotificationManagerCompat.from(context).cancel(DownloadKeeper.REPORT) }
            CANCEL -> intent.getStringExtra(WHICH)?.let { d.remove(it) }
        }
    }
    internal companion object { const val PAUSE = "app.meinplayer.DOWNLOAD_PAUSE"; const val RESUME = "app.meinplayer.DOWNLOAD_WEITER"; const val CANCEL = "app.meinplayer.DOWNLOAD_ABBRECHEN"; const val WHICH = "welcher" }
}
