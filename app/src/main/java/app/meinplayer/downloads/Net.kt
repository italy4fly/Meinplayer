package app.meinplayer.downloads

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** @param wifi WLAN oder Kabel  @param metered kostet vermutlich, auch ein WLAN aus dem Handy eines anderen */
data class Net(val online: Boolean, val wifi: Boolean = false, val metered: Boolean = true, val roaming: Boolean = false)

/** Über welches Netz das Gerät gerade geht. Ohne Auskunft gilt es als kostenpflichtig. */
fun nets(context: Context): StateFlow<Net> {
    val connections = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    fun of(c: NetworkCapabilities?) = if (c == null) Net(false) else Net(
        true, c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
        !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED), Build.VERSION.SDK_INT >= 28 && !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING),
    )
    val state = MutableStateFlow(Net(false))
    runCatching {
        state.value = of(connections.getNetworkCapabilities(connections.activeNetwork))
        connections.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, c: NetworkCapabilities) { state.value = of(c) }
            override fun onLost(network: Network) { state.value = Net(false) }
        })
    }
    return state
}
