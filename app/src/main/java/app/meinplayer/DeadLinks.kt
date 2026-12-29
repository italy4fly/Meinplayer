package app.meinplayer

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Merkt sich Bilder, die es nicht gibt. Sonst fragt jede Karte beim Vorbeiblättern wieder nach demselben toten Logo.
 * @param online Hat das Gerät selbst Internet? Ohne liegt es nicht an der Adresse, und nichts wird gemerkt.
 */
class DeadLinks(private val online: () -> Boolean, private val clock: () -> Long) : Interceptor {
    private val until = object : LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Long>) = size > MAX
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url.toString()
        if (dead(url)) throw IOException("Dieses Bild gab es eben schon nicht")
        val response = try { chain.proceed(request) } catch (e: IOException) {
            // Wer weiterblättert, bricht das Laden ab. Das sagt nichts über die Adresse.
            if (!chain.call().isCanceled() && online()) remember(url, SHORT)
            throw e
        }
        when (response.code) {
            404, 410 -> remember(url, LONG)
            403 -> remember(url, SHORT)
        }
        return response
    }

    @Synchronized private fun dead(url: String): Boolean { val end = until[url] ?: return false; return (clock() < end).also { if (!it) until.remove(url) } }
    @Synchronized private fun remember(url: String, ms: Long) { until[url] = clock() + ms }

    /** Neues Netz oder neu geladene Inhalte: Jede Adresse bekommt wieder eine Chance. */
    @Synchronized fun clear() = until.clear()

    companion object {
        const val MAX = 2_000
        /** Gelöscht bleibt meist gelöscht. */
        const val LONG = 6 * 60 * 60_000L
        /** Ein Server, der gerade nicht antwortet oder ablehnt, kann gleich wieder da sein. */
        const val SHORT = 2 * 60_000L

        fun online(context: Context): Boolean = context.getSystemService(ConnectivityManager::class.java).run { getNetworkCapabilities(activeNetwork) }
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

        /** Meldet jedes neue Netz. Lebt so lange wie der Prozess. */
        fun onNetwork(context: Context, action: () -> Unit) {
            // Android erlaubt nur eine begrenzte Zahl solcher Anmeldungen; ohne sie läuft die Merkzeit eben von selbst ab.
            runCatching { context.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() { override fun onAvailable(network: Network) = action() }) }
        }
    }
}
