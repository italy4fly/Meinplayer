package app.meinplayer.data

import app.meinplayer.core.Credentials
import app.meinplayer.core.HomeLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

/**
 * Ein Zugang beim Anbieter.
 * @param id aus Server und Benutzername: Derselbe Zugang heisst auf jedem Gerät gleich und steht nach dem Abgleich nur einmal da
 * @param credentials null = gelöscht; der Eintrag bleibt, damit kein anderes Gerät ihn zurückbringt
 * @param name leer = "Zugang 1", "Zugang 2", … nach der Reihenfolge
 * @param mark wann zuletzt geändert
 */
@Serializable
data class Login(val id: String, val credentials: Credentials?, val name: String = "", val rank: Int = 0, val mark: Long = 0)

/** Alles rund um die Zugänge. Liegt nur verschlüsselt im [Vault] und nie bei den Profilen. */
@Serializable
data class Keyring(
    val logins: List<Login> = emptyList(),
    /** Zugänge im Heimnetz teilen. Einmal beantwortet, gilt es für alle verbundenen Geräte; [shareMark] 0 = noch nie gefragt. */
    val share: Boolean = false,
    val shareMark: Long = 0,
    /** Nur dieses Gerät macht nicht mit, etwa nach dem Abmelden. */
    val apart: Boolean = false,
) {
    val usable: List<Login> get() = logins.filter { it.credentials != null }.sortedWith(compareBy({ it.rank }, { it.id }))
}

/** Was beim Abgleich übertragen wird, eigens und verschlüsselt, nur zwischen gekoppelten Geräten ab Version 3.2. */
@Serializable
data class SharedLogins(val logins: List<Login>) {
    fun bytes() = Json.encodeToString(this).toByteArray()
    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun of(bytes: ByteArray): SharedLogins = json.decodeFromString(String(bytes))
    }
}

/** Der jüngere Stand jedes Zugangs gewinnt; bei Gleichstand kommt überall dasselbe heraus, und gelöscht bleibt gelöscht. */
internal fun merge(a: List<Login>, b: List<Login>): List<Login> = (a + b).groupBy { it.id }.map { (_, l) ->
    l.maxWith(compareBy({ it.mark }, { it.credentials == null }, { it.name }, { -it.rank }, { it.credentials?.password }, { it.credentials?.server }))
}.sortedBy { it.id }

fun loginId(c: Credentials) = HomeLink.digest("${c.server.trimEnd('/').lowercase(Locale.ROOT)}\n${c.username}".toByteArray()).take(12)

/** Hält die Zugänge im Speicher und im [Vault] gleich. */
class LoginStore(private val vault: Vault, private val clock: () -> Long = System::currentTimeMillis) {
    /** Es liegt etwas da, lässt sich aber gerade nicht entschlüsseln. Bis sich jemand neu anmeldet, wird dann nichts überschrieben. */
    private var unreadable = false
    /** Trotzdem von den anderen Geräten holen; gesichert wird erst, wenn etwas kam. */
    private var fetching = false
    private val json = Json { ignoreUnknownKeys = true }
    private val _ring = MutableStateFlow<Keyring?>(null)
    /** null, solange noch nichts gelesen ist. */
    val ring: StateFlow<Keyring?> = _ring.asStateFlow()
    private val _unsaved = MutableStateFlow(false)
    /** Der letzte Stand liess sich nicht sichern: Nach einem Neustart müsste man sich neu anmelden. */
    val unsaved: StateFlow<Boolean> = _unsaved.asStateFlow()

    /** Dauert auf manchen Geräten; nicht auf dem Hauptfaden aufrufen. */
    @Synchronized
    fun open() {
        if (_ring.value != null) return
        val saved = read()
        // Bis Version 3.1 gab es nur einen Zugang, an anderer Stelle. Er verschwindet dort erst, wenn der neue Platz ihn sicher hat.
        val old = vault.old()
        unreadable = saved == null && old == null && vault.stored()
        val moving = old?.takeIf { c -> saved == null || !saved.apart && saved.logins.none { it.id == loginId(c) } }?.let { Login(loginId(it), it, mark = 1) }
        _ring.value = (saved ?: Keyring()).let { if (moving != null) it.copy(logins = it.logins + moving) else it }
        if (old != null && (moving == null || save() && read() == _ring.value)) vault.forgetOld()
    }

    private fun read(): Keyring? = vault.read()?.let { try { json.decodeFromString<Keyring>(it) } catch (_: IllegalArgumentException) { null } }

    private fun save(): Boolean {
        val ok = runCatching { vault.write(json.encodeToString(_ring.value!!)) }.isSuccess
        _unsaved.value = !ok
        return ok
    }

    @Synchronized
    private fun change(edit: (Keyring) -> Keyring) {
        val old = _ring.value ?: Keyring()
        val next = edit(old)
        if (next == old) return
        _ring.value = next
        if (!unreadable) save()
    }

    /** Name und Reihenfolge. Solange nichts geteilt wird, sagt eine Änderung daran nichts darüber, wessen Passwort stimmt. */
    private fun Keyring.touched(l: Login) = if (share && !apart || l.mark > 2) l.stamped() else l
    private fun Login.stamped() = copy(mark = maxOf(clock(), mark + 1))

    /** Neu dazu, oder ein neues Passwort für einen, den es schon gibt. */
    @Synchronized
    fun put(credentials: Credentials) { unreadable = false; change { r -> insert(r, credentials) } }
    private fun insert(r: Keyring, credentials: Credentials): Keyring {
        val id = loginId(credentials)
        val known = r.logins.firstOrNull { it.id == id }
        if (known?.credentials == credentials) return r
        val rank = known?.takeIf { it.credentials != null }?.rank ?: ((r.usable.maxOfOrNull { it.rank } ?: -1) + 1)
        return r.copy(logins = r.logins.filter { it.id != id } + Login(id, credentials, known?.name.orEmpty(), rank, known?.mark ?: 0).stamped())
    }

    fun rename(id: String, name: String) = change { r -> r.copy(logins = r.logins.map { if (it.id == id && it.name != name.trim()) r.touched(it.copy(name = name.trim().take(24))) else it }) }

    fun move(id: String, by: Int) = change { r ->
        val order = r.usable.toMutableList()
        val at = order.indexOfFirst { it.id == id }
        val to = at + by
        if (at < 0 || to !in order.indices) return@change r
        order.add(to, order.removeAt(at))
        val ranks = order.withIndex().associate { (i, l) -> l.id to i }
        r.copy(logins = r.logins.map { l -> ranks[l.id]?.takeIf { it != l.rank }?.let { r.touched(l.copy(rank = it)) } ?: l })
    }

    /** Wird geteilt, verschwindet er auf allen Geräten, sonst nur hier. */
    fun remove(id: String) = change { r -> if (!r.share || r.apart) r.copy(logins = r.logins.filter { it.id != id }) else r.copy(logins = r.logins.map { if (it.id == id && it.credentials != null) it.copy(credentials = null, name = "").stamped() else it }) }

    /** Teilen für alle Geräte ein- oder ausschalten. Wer es einschaltet, macht auch selbst wieder mit. */
    fun share(on: Boolean) = change { if (!on && it.apart) it else it.copy(share = on, shareMark = maxOf(clock(), it.shareMark + 1), apart = if (on) false else it.apart) }

    /** Dieses Gerät vergisst alles und nimmt auch von den anderen nichts mehr an, bis jemand das Teilen hier wieder einschaltet. */
    @Synchronized
    fun clear() {
        // Erst weg damit: Das muss auch gelingen, wenn sich gerade nichts verschlüsseln lässt.
        vault.forget()
        unreadable = false
        change { it.copy(logins = emptyList(), apart = true) }
    }

    /** Ein neuer Verbund oder gar keiner mehr: Ein früheres Ja galt den Geräten von damals. */
    fun fresh() = change { it.copy(logins = it.logins.filter { l -> l.credentials != null }, share = false, shareMark = 0, apart = false) }

    /** Der Anbieter hat ihn angenommen. Beim ersten Zusammenführen gewinnt so das Passwort, das stimmt, und nicht ein altes von einem anderen Gerät. */
    fun proven(id: String) = change { r -> r.copy(logins = r.logins.map { if (it.id == id && it.mark == 1L) it.copy(mark = 2) else it }) }

    /** Nach dem Abmelden wieder von den anderen Geräten annehmen. Ob geteilt wird, bestimmen weiterhin sie. */
    @Synchronized
    fun rejoin() {
        if (unreadable) read()?.let { _ring.value = it; unreadable = false }
        fetching = unreadable
        change { it.copy(apart = false) }
    }

    // ---- Abgleich ----

    /** Eine Antwort von einem anderen Gerät, falls sie jünger ist. */
    internal fun answered(share: Boolean, mark: Long) = change { if (it.apart || mark < it.shareMark || mark == it.shareMark && (it.share || !share)) it else it.copy(share = share, shareMark = mark) }
    @Synchronized
    internal fun take(other: SharedLogins) {
        change { if (it.apart || !it.share) it else it.copy(logins = merge(it.logins, other.logins)) }
        if (unreadable && fetching && _ring.value!!.usable.isNotEmpty()) { unreadable = false; save() }
    }
    internal fun shared() = ring.value?.takeIf { !it.apart && (!unreadable || fetching) }?.let { SharedLogins(it.logins.sortedBy { l -> l.id }) }
}
