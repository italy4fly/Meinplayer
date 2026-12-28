package app.meinplayer

import app.meinplayer.core.Credentials
import app.meinplayer.data.LoginStore
import app.meinplayer.data.Sync
import app.meinplayer.data.UserStore
import app.meinplayer.data.Vault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/** Ein zweites Gerät für die Gerätetests. Liest Befehle von der Eingabe und schreibt auf, was sich ändert. */
fun main(args: Array<String>) {
    val dir = File(args[0]).apply { mkdirs() }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val user = UserStore(dir, scope)
    val logins = LoginStore(Vault(dir)).also { it.open() }
    val sync = Sync(dir, user, scope, args[1], canHost = true, logins = logins, version = "3.2")
    fun say(s: String) { println(s); System.out.flush() }
    scope.launch { sync.code.collect { say("CODE ${it ?: "-"}") } }
    scope.launch { sync.peers.collect { p -> if (p.isNotEmpty()) say("GERAETE ${p.joinToString { "${it.name} ${it.host}:${it.port} ${it.at}" }}") } }
    scope.launch { user.family.collect { f -> say("FAVORITEN ${f.active.data.favorites} WEITER ${f.active.data.progress.keys} PROFILE ${f.profiles.map { it.name }}") } }
    scope.launch { logins.ring.collect { r -> say("ZUGAENGE ${r?.usable?.map { it.credentials!!.username }} TEILEN ${r?.share}") } }
    sync.start()
    while (true) {
        val line = (readlnOrNull() ?: break).split(' ', limit = 2)
        when (line[0]) {
            "name" -> user.editProfile(user.active.id) { it.copy(name = line[1]) }
            "favorit" -> user.toggleFavorite(line[1])
            // Benutzername, Passwort und Server, dann auf alle Geräte verteilen.
            "zugang" -> line[1].split(' ').let { (u, p, s) -> logins.put(Credentials(s, u, p)); logins.share(true) }
            "code" -> sync.host()
            // Das andere Gerät zeigt den Code. Wer hier schaut, ist dort das erste erwachsene Profil.
            "verbinden" -> scope.launch {
                try {
                    val i = sync.knock(line[1])
                    sync.join(i, mapOf(user.active.id to i.shared.profiles.first { !it.child }.id))
                    say("VERBUNDEN mit ${i.from}")
                } catch (e: Sync.JoinException) { say("VERBUNDEN nicht: ${e.message}") }
            }
            "jetzt" -> scope.launch { say("ERREICHT ${sync.now()}") }
        }
    }
    kotlin.system.exitProcess(0)
}
