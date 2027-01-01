package app.meinplayer.tv

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.meinplayer.core.Credentials
import app.meinplayer.core.CredentialsParser
import app.meinplayer.core.LoginPage
import app.meinplayer.core.XtreamException
import app.meinplayer.graph
import app.meinplayer.playback.LanAddress
import app.meinplayer.ui.BrandMark
import app.meinplayer.ui.FETCH_HOW
import app.meinplayer.ui.PoweredBy
import app.meinplayer.ui.fetchLogins
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.security.SecureRandom

private fun qr(text: String): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
    return Bitmap.createBitmap(m.width, m.height, Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until m.height) for (x in 0 until m.width) setPixel(x, y, if (m[x, y]) 0xFF0B0F17.toInt() else 0xFFFFFFFF.toInt())
    }
}

/** Am bequemsten vom Handy aus; wer mag, tippt mit der Fernbedienung. */
@Composable
fun TvLogin() {
    val context = LocalContext.current
    val graph = context.graph
    val spots = remember { Spots() }
    val code = remember { "%04d".format(SecureRandom().nextInt(10_000)) }
    // Die Anmeldung läuft auf dem Faden der kleinen Seite, damit das Handy gleich erfährt, ob es geklappt hat.
    val page = remember {
        LoginPage(code) { c -> try { runBlocking { graph.repository.login(c) }; null } catch (e: XtreamException) { e.message ?: "Das hat nicht geklappt." } }
    }
    DisposableEffect(Unit) { onDispose { page.close() } }
    val address by produceState(LanAddress.find(context)) { while (true) { delay(3_000); value = LanAddress.find(context) } }
    var byHand by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val family by graph.user.family.collectAsStateWithLifecycle()
    val busy by graph.sync.busy.collectAsStateWithLifecycle()
    var joining by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val gate = rememberTvGate()
    if (joining) TvJoin { joining = false }

    CompositionLocalProvider(LocalSpots provides spots) {
        Entry(if (byHand) "SERVER" else "tippen")
        LaunchedEffect(byHand) { spots.last = null; spots.tend { spots.last != null } }
        Box(Modifier.fillMaxSize().padding(EdgeX, EdgeY)) {
            if (byHand) ByHand { byHand = false } else Row(Modifier.fillMaxSize(), Arrangement.spacedBy(56.dp), Alignment.CenterVertically) {
                // Mit grosser Schrift weicht das Zeichen: Die Knöpfe müssen immer ganz zu sehen sein.
                val large = LocalDensity.current.fontScale > 1.15f
                Column(Modifier.weight(1f), Arrangement.spacedBy(14.dp)) {
                    if (!large) BrandMark(Modifier.size(64.dp))
                    Text("Willkommen bei MeinPlayer", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    Text("Melde deinen Fernseher ganz bequem mit dem Handy an:", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Step(1, "Richte die Kamera deines Handys auf den Code rechts. Das Handy muss im selben WLAN sein.")
                    Step(2, "Kopiere die Nachricht deines Anbieters und füge sie auf der Seite ein.")
                    Step(3, "Tippe auf „Fernseher anmelden“. Hier geht es dann von selbst weiter.")
                    TvButton("Lieber mit der Fernbedienung tippen", "tippen", Modifier.padding(top = 10.dp)) { byHand = true }
                    TvButton(if (family.link == null) "Von einem anderen Gerät übernehmen" else if (busy) "Suche deine Geräte …" else "Von verbundenen Geräten übernehmen", "andere", enabled = !busy) {
                        gate { if (family.link == null) joining = true else scope.launch { result = fetchLogins(graph.logins, graph.sync) } }
                    }
                    if (family.link != null) Text(result ?: FETCH_HOW, Modifier.announced(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(Modifier.width(300.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                    val a = address
                    if (a != null) {
                        val url = "http://$a:${page.port}"
                        val image = remember(url) { qr("$url/?code=$code").asImageBitmap() }
                        Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Color.White).padding(18.dp)) { Image(image, "QR-Code", Modifier.size(210.dp), filterQuality = FilterQuality.None) }
                        Text("Oder im Browser: $url", style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                        Text("Code: $code", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                    } else {
                        CircularProgressIndicator()
                        Text("Die Box ist noch nicht im WLAN. Sobald sie verbunden ist, erscheint hier der Code.", textAlign = TextAlign.Center)
                    }
                    PoweredBy()
                }
            }
        }
    }
}

@Composable
private fun Step(number: Int, text: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, androidx.compose.foundation.shape.CircleShape), Alignment.Center) { Text("$number", color = Color.White, style = MaterialTheme.typography.titleMedium) }
    Text(text, Modifier.padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge)
}

private enum class Field(val label: String) { SERVER("Server"), USER("Benutzername"), PASSWORD("Passwort") }

/** Im Wohnzimmer schauen andere mit. Immer gleich viele, damit auch die Länge nichts verrät; lesbar ist das Passwort nur beim Eintippen. */
private const val DOTS = "••••••••"

@Composable
private fun ByHand(onBack: () -> Unit) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    var values by remember { mutableStateOf(mapOf<Field, String>()) }
    var editing by remember { mutableStateOf<Field?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    androidx.activity.compose.BackHandler(onBack = onBack)

    fun login() {
        if (busy) return
        val server = CredentialsParser.normalizeServer(values[Field.SERVER].orEmpty()) ?: run { error = "Die Server-Adresse sieht nicht richtig aus."; return }
        busy = true
        error = null
        scope.launch {
            try { graph.repository.login(Credentials(server, values[Field.USER].orEmpty(), values[Field.PASSWORD].orEmpty())) } catch (e: XtreamException) { error = e.message } finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Column(Modifier.width(520.dp), Arrangement.spacedBy(8.dp)) {
            Text("Zugangsdaten eintippen", Modifier.padding(start = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.headlineMedium)
            Field.entries.forEach { f -> TvEntry(f.name, f.label, values[f]?.let { if (f == Field.PASSWORD) DOTS else it } ?: "Noch leer – OK zum Eintippen", enabled = !busy) { editing = f } }
            Text(error ?: "Die Zugangsdaten werden nur verschlüsselt gespeichert.", Modifier.padding(horizontal = 16.dp).announced(), color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            val buttons = remember { Group() }.apply { entry = "anmelden" }
            FocusArea(buttons) { area ->
                Row(area.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(Apart), Alignment.CenterVertically) {
                    TvButton("Anmelden", "anmelden", enabled = Field.entries.all { !values[it].isNullOrBlank() }) { login() }
                    TvButton("Lieber mit dem Handy", "handy", onClick = onBack)
                    if (busy) CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 3.dp)
                }
            }
        }
    }
    editing?.let { f ->
        TvTextDialog(f.label, values[f].orEmpty(), { editing = null }, secret = true, address = f == Field.SERVER) { text -> values = values + (f to text); editing = null }
    }
}
