package app.meinplayer.data

import app.meinplayer.core.Device
import app.meinplayer.core.HomeLink
import app.meinplayer.core.WrongCodeException
import app.meinplayer.core.replace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Ein gekoppeltes Gerät. @param at letzter Abgleich, Millisekunden  @param version leer bis 3.1, dort lassen sich noch keine Zugänge teilen  @param watch versteht Fragen danach, was dort läuft  @param book gleicht das [Spielbuch] ab; vor 4.8 und am PC 0  @param stays ist immer zuhause erreichbar, antwortet im Schlaf aber langsamer */
@Serializable
data class Peer(val id: String, val name: String, val host: String, val port: Int, val at: Long, val version: String = "", val watch: Int = 0, val book: Int = 0, val stays: Int = 0)

@Serializable
private data class Book(val id: String = UUID.randomUUID().toString().take(12), val peers: List<Peer> = emptyList())

@Serializable
private data class Hello(
    val device: Device, val digest: String,
    /** Stand der Zugänge; null, wenn dieses Gerät dabei nicht mitmacht oder zu alt dafür ist. */
    val logins: String? = null, val share: Boolean = false, val shareMark: Long = 0,
    /** Dieses Gerät beantwortet [ask]. Ältere kennen das Feld nicht und überlesen es; umgekehrt fehlt es bei ihnen, und sie werden nie gefragt. */
    val watch: Int = 0,
    /** Statt eines Abgleichs nur eine kurze Frage. */
    val ask: Ask? = null,
    /** Stand des [Spielbuch]s; null, wenn dieses Gerät keines hat. Ältere überlesen es. */
    val book: String? = null,
    /** Dieses Gerät ist auch mit dunklem Bildschirm erreichbar. Sonst steht es nicht im Gruss, und Ältere überlesen es. */
    val stays: Int = 0,
)

@Serializable
private data class Welcome(val key: String, val device: Device)

/** Hält die Profile auf allen eigenen Geräten gleich. Jedes gleicht sich mit jedem ab, das gerade erreichbar ist; einen Server braucht es nicht. */
class Sync(
    dir: File, private val user: UserStore, private val scope: CoroutineScope, private val name: String,
    /** Der PC ruft nur an: Nähme er Anrufe entgegen, würde die Windows-Firewall fragen. */
    val canHost: Boolean,
    /** Auch mit ausgeschaltetem Bildschirm erreichbar: die Fernbedienung, die immer zuhause liegt. */
    private val always: Boolean = false,
    private val port: Int = HomeLink.PORT,
    /** Hält das WLAN für Rundrufe offen, solange die App zu sehen ist. */
    private val radio: (Boolean) -> Unit = { },
    /** Andere Kategorien gelten erst, wenn die Inhalte neu geladen sind. */
    private val onRules: () -> Unit = { },
    /** Fürs Protokoll: woran eine Verbindung scheiterte. */
    private val log: (String) -> Unit = { },
    private val logins: LoginStore? = null,
    private val version: String = "",
    /** Spielstände, Spielzeit und was sonst seit 4.8 mitgeht. Der PC hat keines. */
    private val book: SpielbuchStore? = null,
    /** Hält das Gerät wach, bis das Zurückgegebene geschlossen wird: solange jemand anruft, und für die letzte Runde beim Weglegen. */
    private val hold: () -> AutoCloseable? = { null },
) {
    private val file = File(dir, "geraete.json")
    private val json = Json { ignoreUnknownKeys = true }
    private var own = try { json.decodeFromString<Book>(file.readPatiently()) } catch (_: IOException) { Book() } catch (_: IllegalArgumentException) {
        // Beiseite damit: So wird die neue Kennung gleich gesichert, statt bei jedem Start wieder eine andere zu sein.
        runCatching { file.replace(File(file.path + ".defekt")) }
        Book()
    }
    private val _peers = MutableStateFlow(own.peers)
    val peers: StateFlow<List<Peer>> = _peers.asStateFlow()

    /** Der gerade gezeigte Code. */
    private val _code = MutableStateFlow<String?>(null)
    val code: StateFlow<String?> = _code.asStateFlow()
    @Volatile private var wrong = 0
    private var expiry: Job? = null
    private val _lapsed = MutableStateFlow(false)
    /** Der Code gilt nicht mehr: zu lange gezeigt oder zu oft falsch eingegeben. */
    val lapsed: StateFlow<Boolean> = _lapsed.asStateFlow()
    private val _joined = MutableStateFlow<Device?>(null)
    /** Wer eben den richtigen Code eingegeben hat. Fertig verbunden ist das Gerät, sobald es unter [peers] steht. */
    val joined: StateFlow<Device?> = _joined.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val key get() = user.family.value.link?.let { Base64.getDecoder().decode(it) }
    val linked get() = user.family.value.link != null

    @Volatile private var server: HomeLink.Server? = null
    @Volatile private var visible = false
    @Volatile private var playing = false
    /** Dann wird von selbst abgeglichen. */
    private val awake get() = visible || playing
    private var loop: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val round = Mutex()
    private var soughtAt = System.nanoTime() - 60_000_000_000
    private var knockedAt = System.nanoTime() - KNOCK
    /** In der letzten Runde fehlte ein Gerät, das sonst immer zuhause ist und sich vor nicht allzu langer Zeit noch gemeldet hat. */
    @Volatile private var missed = false

    init { if (!file.exists()) save(); if (always) scope.launch(Dispatchers.IO) { tend() } }

    /** Beantwortet, was hier läuft. Ohne sagt dieses Gerät nichts dazu, und niemand fragt es. */
    @Volatile var watch: Watch? = null

    // ---- Lebenslauf ----

    /** Die App ist zu sehen. */
    fun start() {
        // Zurück aus einem Spiel läuft die Schleife schon, der eben abgelegte Stand soll trotzdem gleich los.
        if (!visible) wake.trySend(Unit)
        visible = true
        run()
    }

    /** Ein Spiel ist offen: Die App selbst ist dann nicht zu sehen, abgeglichen werden soll trotzdem. [seen] bleibt dabei false. Nur auf dem Hauptfaden, wie [start] und [stop]. */
    fun playing(on: Boolean) {
        if (playing == on) return
        playing = on
        if (on) run() else { wake.trySend(Unit); if (!visible) rest() }
    }

    private fun run() {
        radio(true)
        if (loop?.isActive == true) return
        // Die erste Runde kommt ohnehin sofort.
        wake.tryReceive()
        loop = scope.launch {
            guarded { withContext(Dispatchers.IO) { tend() } }
            launch { user.family.drop(1).collect { wake.trySend(Unit) } }
            launch { logins?.ring?.drop(1)?.collect { wake.trySend(Unit) } }
            // Die gespielte Zeit ändert sich ständig, dafür reicht einmal pro Minute.
            launch { book?.book?.map { b -> b.copy(kids = b.kids.mapValues { it.value.copy(used = emptyMap()) }) }?.distinctUntilChanged()?.drop(1)?.collect { wake.trySend(Unit) } }
            var hurries = 0
            while (true) {
                guarded { if (linked) round() }
                // Ein eben geweckter Fernseher hat oft noch kein Netz, und die Fernbedienung wacht vielleicht gerade erst auf: dann zweimal früher nachfassen.
                if (!missed) hurries = 0
                val pause = if (linked && missed && hurries < HURRY.size) HURRY[hurries++] else 60_000
                // Mehrere Änderungen auf einmal mitnehmen; ohne Änderung einmal pro Minute nachsehen.
                val changed = withTimeoutOrNull(pause) { wake.receive() } != null
                if (changed) delay(12_000)
            }
        }
    }

    /** Die App ist nicht mehr zu sehen: noch einmal abgleichen, dann Ruhe. */
    fun stop() { visible = false; if (!playing) rest() }

    private fun rest() {
        loop?.cancel()
        loop = null
        // Ein gezeigter Code gilt weiter: Wer kurz die App wechselt, um ihn einzugeben, soll nicht von vorn anfangen.
        scope.launch {
            // Der Bildschirm ist vielleicht schon aus, und ohne Halt schliefe das Gerät mitten in dieser Runde ein.
            val held = if (linked) hold() else null
            try {
                // Was eben noch gespielt wurde, soll zur Fernbedienung, auch wenn sie dafür erst aufwachen muss.
                if (_peers.value.none { it.stays > 0 }) last(5_000) else { last(12_000); if (missed && !awake) { delay(3_000); last(8_000) } }
            } finally { held?.close() }
            if (!awake) { radio(false); withContext(Dispatchers.IO) { tend() } }
        }
    }

    /** Vor dem Beenden. Wartet höchstens so lange, auch wenn eine Verbindung hängt. */
    suspend fun last(timeoutMs: Long) { if (linked) { val work = scope.launch(Dispatchers.IO) { round() }; withTimeoutOrNull(timeoutMs) { work.join() } } }

    /** Wartet auf eine Runde, die gerade läuft, höchstens so lange. Eine neue beginnt dafür nicht. */
    suspend fun settle(timeoutMs: Long) { withTimeoutOrNull(timeoutMs) { round.withLock { } } }

    @Volatile private var listening = false
    /** Fragen anderer Geräte auch dann beantworten, wenn die App nicht zu sehen ist. Abgeglichen wird dabei nichts. */
    fun listen(on: Boolean) { if (listening == on) return; listening = on; scope.launch(Dispatchers.IO) { tend() } }

    /** Hört genau dann zu, wenn es etwas zu hören gibt. */
    @Synchronized
    private fun tend() {
        val wanted = canHost && (_code.value != null || linked && (awake || always || listening))
        if (wanted && server == null) server = try {
            HomeLink.Server(own.id, { key }, { _code.value }, ::wrongCode, ::answer, ::welcome, port, hold)
        } catch (_: IOException) { null }
        if (!wanted) { server?.close(); server = null }
    }

    private fun me() = Device(own.id, name, server?.port ?: 0, version)

    // ---- Abgleichen ----

    /** Von Hand angestossen. @return Namen der erreichten Geräte */
    suspend fun now(): List<String> { _busy.value = true; return try { round(seek = true) } finally { _busy.value = false } }

    /** Alle erreichbaren Geräte einmal durch. Danach haben alle denselben Stand, auch die untereinander nicht erreichbaren. */
    private suspend fun round(seek: Boolean = false): List<String> = withContext(Dispatchers.IO) {
        // Die Sperre nie auf dem Hauptfaden: Beim Schliessen am PC wartet er auf genau diese Runde.
        round.withLock {
            val key = key ?: return@withLock emptyList()
            // Wer immer zuhause ist, gibt weiter, was andere verpasst haben. Auf so ein Gerät zu warten lohnt sich.
            val home = _peers.value.filter { it.stays > 0 && it.port > 0 }
            // Ist es seit Wochen still, liegt es wohl in einer Schublade. Geduldig angerufen wird es weiter, aber niemand fasst seinetwegen nach oder bleibt länger wach.
            val expected = home.filter { System.currentTimeMillis() - it.at < SILENT }
            missed = expected.isNotEmpty()
            if (!HomeLink.online() && port == HomeLink.PORT) return@withLock emptyList()
            // Beim Schauen ändert sich die Stelle ständig. Dann reichen die bekannten Adressen, gerufen wird einmal pro Minute.
            val fresh = !seek && _peers.value.any { it.port > 0 } && System.nanoTime() - soughtAt < 55_000_000_000
            /** Kennung und Name derer, die geantwortet haben. */
            val reached: MutableMap<String, String> = ConcurrentHashMap()
            /** Nach einem Neustart des Routers gehört eine gemerkte Adresse vielleicht einem anderen Gerät. Abgeglichen ist dann jenes, das gesuchte aber nicht erreicht. */
            fun ring(f: HomeLink.Found, connectMs: Int = 1_500) = call(f, key, connectMs)?.let { reached[it.id] = it.name; it.id == f.id } == true
            suspend fun reach(all: List<HomeLink.Found>) = coroutineScope { all.groupBy { it.id }.values.map { ways -> async { ways.any { ring(it) } } }.awaitAll() }
            var asleep = emptyList<HomeLink.Found>()
            coroutineScope {
                // Diese gleich an der letzten Adresse anrufen, während die Suche noch läuft: Zum Aufwachen brauchen sie mehr Zeit.
                val early = home.associate { p -> p.id to async { ring(HomeLink.Found(p.host, p.port, p.id), PATIENT) } }
                val found = if (fresh) emptyList() else HomeLink.find(HomeLink.tag(key), own.id, if (seek) 2_200 else 900, knock = seek, port = port).also { soughtAt = System.nanoTime() }
                // Schläft das Funkmodul eines Geräts, hört es Rundrufe nicht, an seiner letzten Adresse antwortet es trotzdem.
                asleep = _peers.value.filter { p -> p.port > 0 && found.none { it.id == p.id } }.map { HomeLink.Found(it.host, it.port, it.id) }
                launch { reach((found + asleep).filter { it.id !in early }) }
                // Vielleicht hat es seit dem letzten Mal eine andere Adresse bekommen, oder es ist eben erst aufgewacht: Wer auf den Ruf antwortet, wird noch einmal angerufen.
                home.forEach { p -> launch { if (!early.getValue(p.id).await()) reach(found.filter { it.id == p.id }) } }
            }
            missed = expected.any { it.id !in reached }
            // Niemand an der alten Adresse, und auf Rundrufe kommt nichts: Vielleicht lässt der Router sie nicht durch. Dann ab und zu überall einzeln anklopfen.
            if (reached.isNotEmpty() && !missed || seek || !awake || asleep.isEmpty() || System.nanoTime() - knockedAt < KNOCK) return@withLock reached.values.toList()
            knockedAt = System.nanoTime()
            reach(HomeLink.find(HomeLink.tag(key), own.id, 2_200, knock = true, port = port).filter { it.id !in reached })
            missed = expected.any { it.id !in reached }
            reached.values.toList()
        }
    }

    /** @return wer geantwortet hat. Das muss nicht sein, wer gesucht war. */
    private fun call(f: HomeLink.Found, key: ByteArray, connectMs: Int = 1_500): Device? = try {
        var who: Device? = null
        HomeLink.call(f.host, f.port, key, connectMs) { line ->
            if (!valid(key)) return@call
            val mine = user.family.value.shared()
            val keys = logins?.shared()
            val pages = book?.shared()
            val greeting = hello(mine, keys, pages)
            line.write(json.encodeToString(greeting).toByteArray())
            val hello = json.decodeFromString<Hello>(String(line.read() ?: throw IOException("aufgelegt")))
            // Die gemerkte Adresse gehört inzwischen diesem Gerät selbst.
            if (hello.device.id == own.id) return@call
            if (hello.digest != greeting.digest) {
                line.write(mine.bytes())
                take(Shared.of(line.read() ?: throw IOException("aufgelegt")), key)
            }
            if (keys != null && sharing(greeting, hello, key)) {
                line.write(keys.bytes())
                takeLogins(line.read() ?: throw IOException("aufgelegt"), key)
            }
            met(hello.device, f.host, hello.watch, hello.book != null, hello.stays)
            who = hello.device
            swap(line, pages, greeting, hello, key, calls = true)
        }
        who
    } catch (e: IOException) {
        // Ausgeschaltete Geräte sind der Normalfall.
        if (e !is java.net.SocketException && e !is java.net.SocketTimeoutException) log("Abgleich mit ${f.host}:${f.port}: ${e.javaClass.simpleName} ${e.message}")
        null
    } catch (e: RuntimeException) {
        // Was immer die Gegenseite schickt, darf den Abgleich mit den anderen nicht beenden.
        // Der Text des Fehlers enthält Teile der Nachricht und gehört darum nicht ins Protokoll.
        log("Abgleich mit ${f.host}:${f.port}: unverständliche Antwort (${e.javaClass.simpleName})")
        null
    }

    private fun hello(mine: Shared, keys: SharedLogins?, pages: Spielbuch?) =
        logins?.ring?.value.let { Hello(me(), mine.digest(), keys?.let { k -> HomeLink.digest(k.bytes()) }, it?.share == true, it?.shareMark ?: 0, if (watch != null) WATCH else 0, book = pages?.digest(), stays = if (always) 1 else 0) }

    /**
     * Gleicht zuerst ab, ob Zugänge überhaupt geteilt werden sollen: Die jüngste Antwort eines Erwachsenen gilt überall.
     * Beide Seiten kommen hier zum selben Schluss, darum weiss jede, ob noch eine Nachricht folgt.
     */
    private fun sharing(mine: Hello, theirs: Hello, key: ByteArray): Boolean {
        if (mine.logins == null || theirs.logins == null || !valid(key)) return false
        logins?.answered(theirs.share, theirs.shareMark)
        val on = if (mine.shareMark == theirs.shareMark) mine.share || theirs.share else if (mine.shareMark > theirs.shareMark) mine.share else theirs.share
        return on && mine.logins != theirs.logins
    }

    private fun takeLogins(bytes: ByteArray, key: ByteArray) { val other = SharedLogins.of(bytes); if (valid(key)) logins?.take(other) }

    /** Ein anderes Gerät ruft an. */
    private fun answer(line: HomeLink.Line, host: String) {
        val key = key ?: return
        try {
            val hello = json.decodeFromString<Hello>(String(line.read() ?: return))
            hello.ask?.let { return reply(line, it, hello.device, key) }
            // Wer keines hat, fragt nicht danach.
            val pages = if (hello.book == null) null else book?.shared()
            val greeting = hello(user.family.value.shared(), logins?.shared(), pages)
            line.write(json.encodeToString(greeting).toByteArray())
            if (hello.digest != greeting.digest) line.read()?.let { take(Shared.of(it), key); line.write(user.family.value.shared().bytes()) }
            if (sharing(greeting, hello, key)) line.read()?.let { takeLogins(it, key); logins?.shared()?.let { k -> if (valid(key)) line.write(k.bytes()) } }
            met(hello.device, host, hello.watch, hello.book != null, hello.stays)
            swap(line, pages, greeting, hello, key, calls = false)
            // Gleich schläft dieses Gerät wieder ein, und vielleicht beendet Android die App im Schlaf. Was es weitergeben soll, muss vorher auf der Platte sein.
            if (always) { user.flush(); book?.flush() }
        } catch (e: IllegalArgumentException) { log("Anruf von $host: unverständlich (${e.javaClass.simpleName})") }
    }

    /**
     * Dritter Teil, nur wenn beide ein [Spielbuch] haben: erst die beiden Bücher, dann jeder Text, der dem anderen fehlt, einzeln und nach Prüfsumme geordnet. Zuerst spricht immer, wer anruft.
     * Beide rechnen mit dem Buch, das zu ihrem Gruss gehört. Übernommen wird erst, wenn alles da ist und stimmt; bricht es vorher ab, ist nichts geschehen.
     * Was hier schiefgeht, bleibt hier: Die Profile sind schon abgeglichen.
     */
    private fun swap(line: HomeLink.Line, mine: Spielbuch?, greeting: Hello, hello: Hello, key: ByteArray, calls: Boolean) {
        val book = book ?: return
        if (mine == null || greeting.book == null || hello.book == null || greeting.book == hello.book) return
        try {
            fun send(bytes: ByteArray) { if (!valid(key)) throw IOException("beendet"); line.write(bytes) }
            fun next() = line.read() ?: throw IOException("aufgelegt")
            if (calls) send(mine.bytes())
            val theirs = spielbuch(next())
            if (!calls) send(mine.bytes())
            val give = missing(theirs, mine).map { book.bytes(it) ?: throw IOException("Text fehlt") }
            fun fetch() {
                val got = missing(mine, theirs).associateWith { sha ->
                    next().also { if (it.size > SpielbuchStore.MOST) throw IOException("Text zu gross"); if (HomeLink.digest(it) != sha) throw IOException("Text beschädigt") }
                }
                if (valid(key)) book.take(theirs, got)
            }
            if (calls) { give.forEach(::send); fetch() } else { fetch(); give.forEach(::send) }
        } catch (e: IOException) { log("Spielbuch: ${e.javaClass.simpleName} ${e.message}") } catch (e: RuntimeException) { log("Spielbuch: unverständlich (${e.javaClass.simpleName})") }
    }

    /** Hat dieses Gerät den Abgleich inzwischen beendet? Dann geht nichts mehr hinaus und nichts mehr hinein. */
    private fun valid(key: ByteArray) = this.key?.contentEquals(key) == true

    private fun take(other: Shared, key: ByteArray) {
        if (!valid(key)) return
        val rules = user.family.value.rules
        user.merge(other)
        if (user.family.value.rules != rules) onRules()
    }

    // ---- Wer schaut gerade? ----

    /** Kurz und ohne Abgleich. Antwortet die Oberfläche nicht rechtzeitig, legt das Gerät einfach auf. */
    private fun reply(line: HomeLink.Line, ask: Ask, from: Device, key: ByteArray) {
        val watch = watch ?: return
        if (ask.to != own.id) return
        val answer = runBlocking { withTimeoutOrNull(3_000) { watch.answer(ask, from) } } ?: return
        if (valid(key)) line.write(json.encodeToString(answer.copy(known = WATCH, id = own.id)).toByteArray())
    }

    /** @return null, wenn dort niemand antwortet */
    private fun ask(host: String, port: Int, ask: Ask, key: ByteArray): Reply? = try {
        var reply: Reply? = null
        HomeLink.call(host, port, key, ANSWER_CONNECT, ANSWER_READ) { line ->
            if (!valid(key)) return@call
            line.write(json.encodeToString(Hello(me(), "", ask = ask)).toByteArray())
            reply = line.read()?.let { json.decodeFromString<Reply>(String(it)) }
        }
        reply?.takeIf { it.known > 0 && it.id == ask.to }?.let { it.copy(now = it.now?.tidy()) }
    } catch (_: IOException) { null } catch (e: RuntimeException) {
        log("Frage an $host:$port: unverständliche Antwort (${e.javaClass.simpleName})")
        null
    }

    private fun askable() = _peers.value.filter { it.watch > 0 && it.port > 0 }

    /**
     * Was auf den anderen Geräten läuft. Wer aus ist oder nicht antwortet, fehlt einfach.
     * @param seek auch dort suchen, wo ein Gerät inzwischen eine andere Adresse hat; dauert eine Sekunde länger
     */
    suspend fun elsewhere(child: Boolean = false, seek: Boolean = false): List<Elsewhere> = withContext(Dispatchers.IO) {
        val key = key ?: return@withContext emptyList()
        val peers = askable()
        if (peers.isEmpty() || !HomeLink.online() && port == HomeLink.PORT) return@withContext emptyList()
        suspend fun all(list: List<Peer>) = coroutineScope { list.map { p -> async { p to ask(p.host, p.port, Ask(p.id, child = child), key) } }.awaitAll() }
        val first = all(peers)
        val lost = first.filter { it.second == null }.map { it.first }
        val moved = if (!seek || lost.isEmpty()) emptyList() else {
            val found = HomeLink.find(HomeLink.tag(key), own.id, 700, port = port)
            all(lost.mapNotNull { p -> found.firstOrNull { it.id == p.id && (it.host != p.host || it.port != p.port) }?.let { p.copy(host = it.host, port = it.port) } })
        }
        (first + moved).mapNotNull { (p, r) -> r?.now?.let { Elsewhere(p.id, p.name, it) } }
    }

    /** Bittet ein Gerät, genau diese Wiedergabe zu beenden. Geht die Antwort unterwegs verloren, fragt es ein zweites Mal: Dort zählt dieselbe Bitte nur einmal. */
    suspend fun handOver(id: String, token: String, place: String): Handover = withContext(Dispatchers.IO) {
        val key = key ?: return@withContext Handover.Silent
        val peer = askable().firstOrNull { it.id == id } ?: return@withContext Handover.Silent
        val wish = Ask(id, token, place = place)
        val r = ask(peer.host, peer.port, wish, key)
            ?: HomeLink.find(HomeLink.tag(key), own.id, 700, port = port).firstOrNull { it.id == id }.let { ask(it?.host ?: peer.host, it?.port ?: peer.port, wish, key) }
            ?: return@withContext Handover.Silent
        val now = r.now
        if (r.done || now == null) Handover.Free(now) else Handover.Changed(now)
    }

    @Synchronized
    private fun met(d: Device, host: String, watch: Int = 0, book: Boolean = false, stays: Int = 0) {
        if (d.id == own.id || !linked) return
        val now = System.currentTimeMillis()
        own = own.copy(peers = (own.peers.filter { it.id != d.id && now - it.at < 90L * 86_400_000 } + Peer(d.id, d.name, host, d.port, now, d.version, watch, if (book) 1 else 0, stays)).sortedBy { it.name })
        _peers.value = own.peers
        save()
    }

    @Synchronized
    private fun save() = try {
        file.writeSafely(json.encodeToString(own).toByteArray())
    } catch (_: IOException) { }

    // ---- Koppeln ----

    /** Zeigt einen Code, mit dem sich ein weiteres Gerät verbinden kann. */
    fun host() {
        _joined.value = null
        _lapsed.value = false
        wrong = 0
        _code.value = HomeLink.newCode()
        expiry?.cancel()
        expiry = scope.launch { delay(10 * 60_000); lapse() }
        scope.launch(Dispatchers.IO) { tend() }
    }

    private fun lapse() { if (_code.value != null) { _lapsed.value = true; stopHosting() } }

    fun stopHosting() {
        expiry?.cancel()
        if (_code.value == null) return
        _code.value = null
        scope.launch(Dispatchers.IO) { tend() }
    }

    private fun wrongCode() { wrong++; if (wrong >= 15) lapse() else if (wrong % 5 == 0) _code.update { it?.let { HomeLink.newCode() } } }

    /** Das andere Gerät kennt den Code: Es bekommt den Schlüssel und sieht, welche Profile es hier gibt. */
    private fun welcome(line: HomeLink.Line, host: String) {
        val key = user.family.value.link ?: Base64.getEncoder().encodeToString(HomeLink.newKey()).also { logins?.fresh(); user.lead(it) }
        line.write(json.encodeToString(Welcome(key, me())).toByteArray())
        line.write(user.family.value.shared().bytes())
        val guest = try { json.decodeFromString<Device>(String(line.read() ?: return)) } catch (_: IllegalArgumentException) { return }
        // Verbunden ist es erst, wenn dort alle Fragen beantwortet sind und es zum ersten Mal anruft.
        synchronized(this) { own = own.copy(peers = own.peers.filter { it.id != guest.id }); _peers.value = own.peers; save() }
        _joined.value = guest
        expiry?.cancel()
        // Bricht dort jemand ab, erfährt es dieses Gerät nicht. Es wartet darum nur eine Weile.
        expiry = scope.launch { delay(5 * 60_000); if (_peers.value.none { it.id == guest.id }) { _joined.value = null; _lapsed.value = true } }
        _code.value = null
        tend()
        wake.trySend(Unit)
    }

    /** Was das andere Gerät beim Koppeln geschickt hat. Hier gilt es erst mit [join]. */
    class Invitation internal constructor(internal val key: String, internal val device: Device, internal val host: String, val shared: Shared) { val from get() = device.name }

    class JoinException(message: String) : Exception(message)

    suspend fun knock(code: String): Invitation = withContext(Dispatchers.IO) {
        if (!HomeLink.online() && port == HomeLink.PORT) throw JoinException("Dieses Gerät ist gerade nicht im WLAN.")
        val found = HomeLink.find(HomeLink.PAIRING, own.id, 3_000, knock = true, hurry = true, port = port)
        if (found.isEmpty()) throw JoinException("Kein Gerät gefunden, das einen Code zeigt. Sind beide im selben WLAN?")
        var wrong = false
        for (f in found) try {
            return@withContext HomeLink.pair(f.host, f.port, code) { line ->
                val welcome = json.decodeFromString<Welcome>(String(line.read() ?: throw IOException("aufgelegt")))
                val shared = Shared.of(line.read() ?: throw IOException("aufgelegt"))
                line.write(json.encodeToString(me()).toByteArray())
                Invitation(welcome.key, welcome.device, f.host, shared)
            }
        } catch (_: WrongCodeException) { wrong = true } catch (e: IOException) { log("Koppeln mit ${f.host}:${f.port}: ${e.javaClass.simpleName} ${e.message}") } catch (_: IllegalArgumentException) { throw JoinException("Auf dem anderen Gerät läuft eine andere Version der App.") }
        throw JoinException(if (wrong) "Der Code stimmt nicht." else "Die Verbindung ist abgebrochen. Versuch es noch einmal.")
    }

    /** @param same eigene Profile und wer sie auf dem anderen Gerät sind */
    fun join(i: Invitation, same: Map<String, String>) {
        val rules = user.family.value.rules
        book?.guest(same.keys)
        user.join(i.key, i.shared, same)
        met(i.device, i.host)
        if (user.family.value.rules != rules) onRules()
        scope.launch(Dispatchers.IO) {
            logins?.fresh()
            tend()
            key?.let { call(HomeLink.Found(i.host, i.device.port, i.device.id), it) }
            round(seek = true)
        }
    }

    /** Ist die App gerade zu sehen? */
    val seen get() = visible

    /** Dieses Gerät macht wieder für sich weiter. Was da ist, bleibt da. */
    fun leave() {
        user.unlink()
        book?.alone()
        synchronized(this) { own = own.copy(peers = emptyList()); _peers.value = emptyList(); save() }
        stopHosting()
        scope.launch(Dispatchers.IO) { if (!linked) logins?.fresh(); tend() }
    }

    companion object {
        /** Steigt, falls ein Gerät einmal mehr versteht. */
        const val WATCH = 1
        private const val ANSWER_CONNECT = 1_200
        /** Etwas länger, als das andere Gerät höchstens überlegt. */
        private const val ANSWER_READ = 3_500
        /** Ein Gerät im Schlaf hört oft erst den dritten Versuch, und der kommt nach rund drei Sekunden. */
        private const val PATIENT = 5_000
        private val HURRY = longArrayOf(5_000, 15_000)
        private const val KNOCK = 10 * 60_000_000_000L
        /** Länger als die meisten Ferien. */
        private const val SILENT = 21L * 86_400_000

        /** Welche Profile zweifellos dieselbe Person sind: gleiche Kennung oder gleicher Name. "Ich" heisst jeder, der seinen Namen nie eingetragen hat. */
        fun matches(own: Family, other: Shared): Map<String, String> {
            val same = LinkedHashMap<String, String>()
            own.profiles.forEach { p -> if (other.profiles.any { it.id == p.id }) same[p.id] = p.id }
            own.profiles.filter { it.id !in same && it.name != Family.DEFAULT_NAME }.forEach { p ->
                other.profiles.firstOrNull { it.child == p.child && it.id !in same.values && it.name.trim().equals(p.name.trim(), true) }?.let { same[p.id] = it.id }
            }
            return same
        }
    }
}
