package app.meinplayer.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.meinplayer.HomeRole
import app.meinplayer.R
import app.meinplayer.core.Credentials
import app.meinplayer.core.CredentialsParser
import app.meinplayer.core.XtreamException
import app.meinplayer.graph
import kotlinx.coroutines.launch

@Composable
fun LoginScreen() {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var server by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun fill(c: Credentials) { server = c.server; username = c.username; password = c.password }

    /** Ein von Hand ins Server-Feld getippter Playlist-Link enthält alles; zerlegt wird er erst beim Anmelden. */
    val link = remember(server) { CredentialsParser.parse(server) }

    fun login() {
        if (link != null) fill(link)
        val address = CredentialsParser.normalizeServer(server)
        if (address == null) { error = "Die Server-Adresse sieht nicht richtig aus."; return }
        focus.clearFocus()
        busy = true
        error = null
        scope.launch {
            try {
                context.graph.repository.login(Credentials(address, username.trim(), password.trim()))
            } catch (e: XtreamException) {
                error = e.message
            } finally {
                busy = false
            }
        }
    }

    /** Wer in irgendein Feld den ganzen Textblock einfügt, bekommt trotzdem alle Felder ausgefüllt. */
    fun typed(old: String, text: String, set: (String) -> Unit) {
        error = null
        // Nur beim Einfügen aufteilen – beim Tippen wäre der Text schon beim ersten Zeichen des Passworts "vollständig".
        val parsed = if (text.length > old.length + 15) CredentialsParser.parse(text) else null
        if (parsed != null) fill(parsed) else set(text.replace("\n", ""))
    }

    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppIcon(R.drawable.ic_live, null, Modifier.size(64.dp), MaterialTheme.colorScheme.primary)
            Text(if (context.graph.remote) "Willkommen bei deiner Fernbedienung" else "Willkommen bei MeinPlayer", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                "Kopiere die Nachricht deines Anbieters mit den Xtream-Zugangsdaten oder deinen Playlist-Link und tippe auf „Einfügen“.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            FilledTonalButton(
                onClick = {
                    val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                    val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    val parsed = CredentialsParser.parse(text)
                    if (parsed != null) { fill(parsed); login() }
                    else error = "In der Zwischenablage sind keine Zugangsdaten. Kopiere die ganze Nachricht mit Benutzername, Passwort und Server."
                },
                modifier = Modifier.fillMaxWidth().height(52.dp), enabled = !busy,
            ) {
                AppIcon(R.drawable.ic_paste, null, Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("Einfügen und anmelden")
            }
            Text("oder selbst eintippen", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            OutlinedTextField(
                server, { typed(server, it) { v -> server = v } }, Modifier.fillMaxWidth(), enabled = !busy, label = { Text("Server") },
                placeholder = { Text("http://beispiel.tv:8080") }, singleLine = true,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            )
            OutlinedTextField(
                username, { typed(username, it) { v -> username = v } }, Modifier.fillMaxWidth(), enabled = !busy, label = { Text("Benutzername") }, singleLine = true,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
            )
            OutlinedTextField(
                password, { typed(password, it) { v -> password = v } }, Modifier.fillMaxWidth(), enabled = !busy, label = { Text("Passwort") }, singleLine = true,
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    ActionIcon(
                        if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                        if (visible) "Passwort verbergen" else "Passwort anzeigen",
                    ) { visible = !visible }
                },
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { login() }),
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
            Button(
                ::login, Modifier.fillMaxWidth().height(52.dp),
                enabled = !busy && (link != null || server.isNotBlank() && username.isNotBlank() && password.isNotBlank()),
            ) { if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Text("Anmelden") }
            if (context.graph.remote) TextButton({ HomeRole.open(context, android.provider.Settings.ACTION_WIFI_SETTINGS) }) { Text("WLAN einstellen") }
            Text(
                "Die Zugangsdaten bleiben verschlüsselt auf diesem Gerät.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
    }
}
