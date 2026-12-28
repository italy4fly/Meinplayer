package app.meinplayer.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import app.meinplayer.core.Credentials
import kotlinx.serialization.json.Json
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Speichert die Zugangsdaten verschlüsselt; der Schlüssel liegt im Android Keystore und verlässt das Gerät nie. */
class Vault(context: Context) {
    private val prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE)

    /** Der einzige Zugang aus Versionen bis 3.1. */
    fun old(): Credentials? = open(KEY)?.let { runCatching { Json.decodeFromString<Credentials>(it) }.getOrNull() }
    fun forgetOld() = prefs.edit { remove(KEY) }

    fun read(): String? = open(RING)
    /** Liegt etwas da, ob lesbar oder nicht? */
    fun stored() = prefs.contains(RING) || prefs.contains(KEY)
    fun forget() = prefs.edit(commit = true) { remove(RING); remove(KEY) }

    /** Der Keystore ist gleich nach dem Einschalten manchmal noch nicht bereit. Deshalb mehrmals versuchen und nie etwas löschen. */
    private fun open(place: String): String? {
        val stored = prefs.getString(place, null) ?: return null
        repeat(4) { attempt ->
            if (attempt > 0) Thread.sleep(300L * attempt)
            try {
                val key = known() ?: return@repeat
                val (iv, data) = stored.split(':').map { Base64.decode(it, Base64.NO_WRAP) }
                val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
                return String(cipher.doFinal(data))
            } catch (_: Exception) {
                // Bleibt es dabei, meldet man sich neu an; das überschreibt den alten Eintrag.
            }
        }
        return null
    }

    @Throws(GeneralSecurityException::class)
    fun write(text: String) {
        val cipher = try {
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, known() ?: create()) }
        } catch (_: GeneralSecurityException) {
            // Ein unbrauchbar gewordener Schlüssel würde das Speichern sonst für immer verhindern.
            store().deleteEntry(KEY)
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, create()) }
        }
        val data = cipher.doFinal(text.toByteArray())
        prefs.edit { putString(RING, listOf(cipher.iv, data).joinToString(":") { Base64.encodeToString(it, Base64.NO_WRAP) }) }
    }

    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun known() = store().getKey(KEY, null) as? SecretKey

    private fun create(): SecretKey =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
        }.generateKey()

    private companion object {
        /** Name des Schlüssels im Keystore und Platz des alten Eintrags. */
        const val KEY = "credentials"
        const val RING = "zugaenge"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
