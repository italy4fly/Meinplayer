package app.meinplayer

import app.meinplayer.data.Sync
import app.meinplayer.data.UserStore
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
    val sync = Sync(dir, user, scope, args[1], canHost = true)
    fun say(s: String) { println(s); System.out.flush() }
    scope.launch { sync.code.collect { say("CODE ${it ?: "-"}") } }
    scope.launch { sync.peers.collect { p -> if (p.isNotEmpty()) say("GERAETE ${p.joinToString { "${it.name} ${it.host}:${it.port} ${it.at}" }}") } }
    scope.launch { user.family.collect { f -> say("FAVORITEN ${f.active.data.favorites} WEITER ${f.active.data.progress.keys} PROFILE ${f.profiles.map { it.name }}") } }
    sync.start()
    while (true) {
        val line = (readlnOrNull() ?: break).split(' ', limit = 2)
        when (line[0]) {
            "name" -> user.editProfile(user.active.id) { it.copy(name = line[1]) }
            "favorit" -> user.toggleFavorite(line[1])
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
