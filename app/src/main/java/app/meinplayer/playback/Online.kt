package app.meinplayer.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Hat das Gerät gerade überhaupt ein Netz? Ob dahinter das Internet geht, zeigt sich erst beim Laden. */
fun online(context: Context): StateFlow<Boolean> {
    val net = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    val state = MutableStateFlow(true)
    // Ohne Auskunft lieber versuchen als ewig warten.
    runCatching {
        state.value = net.activeNetwork != null
        net.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { state.value = true }
            // Kommt nur, wenn kein anderes Netz einspringt. Hier nachzufragen wäre falsch: Android nennt in diesem Moment oft noch das verlorene.
            override fun onLost(network: Network) { state.value = false }
        })
    }.onFailure { state.value = true }
    return state
}

/** Zählt, wie oft das Gerät in ein anderes Netz gewechselt ist, zum Beispiel vom WLAN ins Mobilnetz vor der Haustür. */
fun moves(context: Context): StateFlow<Int> {
    val state = MutableStateFlow(0)
    runCatching {
        context.applicationContext.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            private var last: Network? = null
            override fun onAvailable(network: Network) { if (last != null && last != network) state.value++; last = network }
        })
    }
    return state
}
