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
            override fun onLost(network: Network) { state.value = net.activeNetwork != null }
        })
    }.onFailure { state.value = true }
    return state
}
