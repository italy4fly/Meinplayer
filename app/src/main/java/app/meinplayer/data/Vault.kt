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

    /** Der Keystore ist gleich nach dem Einschalten manchmal noch nicht bereit. Deshalb mehrmals versuchen und nie etwas löschen. */
    fun load(): Credentials? {
        val stored = prefs.getString(KEY, null) ?: return null
        repeat(4) { attempt ->
            if (attempt > 0) Thread.sleep(300L * attempt)
            try {
                val key = known() ?: return@repeat
                val (iv, data) = stored.split(':').map { Base64.decode(it, Base64.NO_WRAP) }
                val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
                return Json.decodeFromString<Credentials>(String(cipher.doFinal(data)))
            } catch (_: Exception) {
                // Bleibt es dabei, meldet man sich neu an; das überschreibt den alten Eintrag.
            }
        }
        return null
    }

    @Throws(GeneralSecurityException::class)
    fun save(credentials: Credentials) {
        val cipher = try {
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, known() ?: create()) }
        } catch (_: GeneralSecurityException) {
            // Ein unbrauchbar gewordener Schlüssel würde das Speichern sonst für immer verhindern.
            store().deleteEntry(KEY)
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, create()) }
        }
        val data = cipher.doFinal(Json.encodeToString(credentials).toByteArray())
        prefs.edit { putString(KEY, listOf(cipher.iv, data).joinToString(":") { Base64.encodeToString(it, Base64.NO_WRAP) }) }
    }

    fun clear() = prefs.edit { remove(KEY) }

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
        const val KEY = "credentials"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
