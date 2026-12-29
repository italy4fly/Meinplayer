package app.meinplayer.autoprobe

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri

/** Anleitung und Ergebnis auf dem Handy. Hier läuft kein Film. */
class PhoneActivity : CarActivity() {
    private var allowed by mutableStateOf(false)
    private var hint by mutableStateOf<String?>(null)
    private val ask = registerForActivityResult(RequestMultiplePermissions()) {
        allowed = gpsAllowed()
        // Nach zweimal Nein fragt Android nicht mehr; dann hilft nur noch die Einstellung.
        if (!allowed) hint = "Der genaue Standort ist nicht erlaubt. Die Probe geht auch so. Ändern kannst du es in den Android-Einstellungen dieser App."
    }

    // Einmal beim Öffnen entschieden; so passt die Seite auch, falls Android Auto doch diese statt der Auto-Seite öffnet.
    private val onCar by lazy { displayId() != Display.DEFAULT_DISPLAY }
    override val forCar get() = onCar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!onCar) setContent { PhoneScreen(probe.store, allowed, hint, ::askForGps, ::openAndroidAuto, ::share) }
    }
    override fun onResume() { super.onResume(); allowed = gpsAllowed() }

    private fun askForGps() = ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))

    /** Zuerst die Einstellungen, die Android Auto selbst anbietet, sonst die Seite der App in Android. */
    private fun openAndroidAuto() {
        val ways = listOf(
            Intent(Intent.ACTION_APPLICATION_PREFERENCES).setPackage(ANDROID_AUTO),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$ANDROID_AUTO".toUri()),
        )
        val opened = ways.any { try { startActivity(it); true } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false } }
        hint = if (opened) null else "Das ging nicht. Suche in den Android-Einstellungen nach «Android Auto»."
    }

    private fun share() = startActivity(Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "MeinPlayer Auto Probe: Ergebnis").putExtra(Intent.EXTRA_TEXT, probe.store.report()),
        "Ergebnis teilen",
    ))
}

private val STEPS = listOf(
    "Öffne die Einstellungen von Android Auto. Der Knopf unten führt dich hin. Siehst du dort nur die App-Info, tippe auf «Zusätzliche Einstellungen in der App».",
    "Tippe ganz unten auf «Version» und danach zehnmal auf «Version und Berechtigungsinfo». Bestätige mit OK.",
    "Tippe oben rechts auf die drei Punkte und dann auf «Entwicklereinstellungen».",
    "Schalte «Unbekannte Quellen» ein.",
    "Geh zurück, tippe auf «Launcher anpassen» und setze bei «MeinPlayer Auto Probe» den Haken. Fehlt sie in der Liste, starte das Handy neu und schau noch einmal.",
    "Verbinde das Handy mit dem Auto. War es schon verbunden, trenne es einmal kurz.",
    "Stell das Auto auf P und öffne «MeinPlayer Auto Probe» auf der Anzeige im Auto.",
    "Tippe dort auf «Film starten». Schau auf das Bild und hör, ob der Ton aus dem Auto kommt.",
)

@Composable
internal fun PhoneScreen(store: Store, allowed: Boolean, hint: String?, onGps: () -> Unit, onSettings: () -> Unit, onShare: () -> Unit, startWithResult: Boolean = false) = ProbeTheme {
    var result by rememberSaveable { mutableStateOf(startWithResult) }
    Box(Modifier.fillMaxSize().background(Night).safeDrawingPadding(), Alignment.TopCenter) {
        if (result) { BackHandler { result = false }; ResultPage(store, onShare) { result = false } }
        else GuidePage(store, allowed, hint, onGps, onSettings) { result = true }
    }
}

@Composable
private fun Sheet(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(14.dp), content = content)

@Composable
private fun GuidePage(store: Store, allowed: Boolean, hint: String?, onGps: () -> Unit, onSettings: () -> Unit, onResult: () -> Unit) = Sheet {
    Heading("MeinPlayer Auto Probe")
    Body("Diese kleine App prüft nur eines: Läuft ein Film auf der Anzeige in deinem geparkten Auto? Sie bringt einen eigenen Testfilm mit und ist als Spiel angemeldet, weil Android Auto im Stand nur Spiele öffnet.")
    STEPS.forEachIndexed { i, step ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${i + 1}.", Modifier.widthIn(min = 24.dp), color = Gold, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
            Text(step, color = Bright, fontSize = 17.sp, lineHeight = 24.sp)
        }
    }
    PhoneButton("Android Auto öffnen", true, onSettings)
    hint?.let { Text(it, color = Gold, fontSize = 16.sp, lineHeight = 22.sp) }
    Heading("Während der Fahrt", small = true)
    Body("Android Auto schliesst die App, sobald du losfährst. Mit dem Standort sperrt sie sich zusätzlich selbst, wenn das Auto rollt. Gelesen wird nur das Tempo, nur solange die Seite im Auto offen ist, und nichts davon wird gespeichert oder geteilt.")
    if (allowed) Text("Standort ist erlaubt, die zusätzliche Sperre ist bereit.", color = Gold, fontSize = 17.sp, lineHeight = 24.sp)
    else PhoneButton("Standort erlauben (freiwillig)", false, onGps)
    Heading("Danach", small = true)
    PhoneButton(if (store.events.isEmpty()) "Ergebnis ansehen" else "Ergebnis ansehen (${store.events.size})", false, onResult)
}

@Composable
private fun ResultPage(store: Store, onShare: () -> Unit, onBack: () -> Unit) = Sheet {
    Heading("Ergebnis")
    if (store.events.isEmpty()) Body("Noch nichts beobachtet. Öffne die App zuerst auf der Anzeige im Auto.")
    else {
        Body("Das hat die App selbst bemerkt. Ob das Bild wirklich zu sehen und der Ton im Auto zu hören war, weisst nur du. Schreib es beim Teilen dazu.")
        PhoneButton("Ergebnis teilen", true, onShare)
        store.events.asReversed().forEach {
            Column { Text(it.time, color = Soft, fontSize = 14.sp); Text(it.text, color = Bright, fontSize = 17.sp, lineHeight = 23.sp) }
        }
        PhoneButton("Liste leeren", false, store::clear)
    }
    PhoneButton("Zurück zur Anleitung", false, onBack)
}

@Composable
private fun Heading(text: String, small: Boolean = false) = Text(text, color = Bright, fontSize = if (small) 20.sp else 28.sp, fontWeight = FontWeight.Bold)
@Composable
private fun Body(text: String) = Text(text, color = Soft, fontSize = 17.sp, lineHeight = 24.sp)
@Composable
private fun PhoneButton(text: String, main: Boolean, onClick: () -> Unit) = Button(
    onClick, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp),
    colors = ButtonDefaults.buttonColors(if (main) Gold else Raised, if (main) Night else Bright),
) { Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
