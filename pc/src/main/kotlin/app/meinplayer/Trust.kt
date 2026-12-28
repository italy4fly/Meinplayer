package app.meinplayer

import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Vertraut den mitgelieferten Zertifikaten und dazu denen von Windows. Virenscanner, die in https hineinsehen,
 * hinterlegen ihr eigenes nur dort; ohne das käme auf solchen PCs keine Verbindung zustande.
 */
class Trust : X509TrustManager {
    private fun of(store: KeyStore?) = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).run { init(store); trustManagers.filterIsInstance<X509TrustManager>().first() }
    private val own = of(null)
    private val system = if (onWindows) runCatching { of(KeyStore.getInstance("Windows-ROOT").apply { load(null, null) }) }.getOrNull() else null

    override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) = try {
        own.checkServerTrusted(chain, type)
    } catch (e: CertificateException) {
        (system ?: throw e).checkServerTrusted(chain, type)
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) = own.checkClientTrusted(chain, type)
    override fun getAcceptedIssuers(): Array<X509Certificate> = own.acceptedIssuers + system?.acceptedIssuers.orEmpty()
}
