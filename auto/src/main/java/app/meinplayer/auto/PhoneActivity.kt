package app.meinplayer.auto

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.os.RemoteException
import android.provider.Settings
import android.view.Display
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import app.meinplayer.draht.Home
import app.meinplayer.draht.Phase
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Prüfzeilen, Anleitung und Bericht auf dem Handy. Hier läuft nie ein Film. */
class PhoneActivity : CarActivity() {
    private var allowed by mutableStateOf(false)
    private var hint by mutableStateOf<String?>(null)
    private var home by mutableStateOf<Home?>(null)
    private val watch = object : LinkUser { override fun tied() = look(); override fun changed() = look() }
    private val ask = registerForActivityResult(RequestMultiplePermissions()) {
        allowed = gpsAllowed()
        // Nach zweimal Nein fragt Android nicht mehr; dann hilft nur noch die Einstellung.
        if (!allowed) hint = "Der genaue Standort ist nicht erlaubt. Die App geht auch so. Ändern kannst du es in den Android-Einstellungen dieser App."
    }

    // Einmal beim Öffnen entschieden; so passt die Seite auch, falls Android Auto doch diese statt der Auto-Seite öffnet.
    private val onCar by lazy { displayId() != Display.DEFAULT_DISPLAY }
    override val forCar get() = onCar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!onCar) setContent { PhoneScreen(car.store, checks(car.link.tie, home, allowed), allowed, hint, ::askForGps, ::openAndroidAuto, ::share) }
    }
    override fun onStart() { super.onStart(); if (!onCar) car.link.hold(watch) }
    override fun onStop() { super.onStop(); if (!onCar) car.link.drop(watch) }
    /** Fragt nur, ob jemand angemeldet ist. */
    private fun look() {
        val host = car.link.host ?: return run { home = null }
        car.scope.launch { val h = withContext(car.io) { try { host.home() } catch (_: RemoteException) { null } catch (_: SecurityException) { null } }; if (car.link.host === host) home = h }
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
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "MeinPlayer Auto: Bericht").putExtra(Intent.EXTRA_TEXT, car.store.report()),
        "Bericht teilen",
    ))
}

internal data class Check(val good: Boolean, val text: String)

/** Was fürs Auto bereit ist und was noch fehlt. */
internal fun checks(tie: Tie, home: Home?, allowed: Boolean) = listOf(
    if (tie in setOf(Tie.SEARCHING, Tie.READY)) Check(tie == Tie.READY, if (tie == Tie.READY) "MeinPlayer gefunden." else "Suche MeinPlayer …") else Check(false, tie.text),
    when {
        home?.phase == Phase.READY -> Check(true, "Du bist angemeldet.")
        home == null || tie != Tie.READY -> Check(false, "Anmeldung noch nicht geprüft.")
        else -> Check(false, home.text ?: if (home.phase == Phase.LOGGED_OUT) "Melde dich am Handy in MeinPlayer an." else Tie.SEARCHING.text)
    },
    Check(allowed, if (allowed) "Zweite Sperre erlaubt." else "Zweite Sperre nicht erlaubt (freiwillig)."),
)

private val STEPS = listOf(
    "Öffne die Einstellungen von Android Auto. Der Knopf unten führt dich hin. Siehst du dort nur die App-Info, tippe auf «Zusätzliche Einstellungen in der App».",
    "Tippe ganz unten auf «Version» und danach zehnmal auf «Version und Berechtigungsinfo». Bestätige mit OK.",
    "Tippe oben rechts auf die drei Punkte und dann auf «Entwicklereinstellungen».",
    "Schalte «Unbekannte Quellen» ein.",
    "Geh zurück, tippe auf «Launcher anpassen» und setze bei «MeinPlayer Auto» den Haken. Fehlt sie in der Liste, starte das Handy neu und schau noch einmal.",
    "Verbinde das Handy mit dem Auto. War es schon verbunden, trenne es einmal kurz.",
    "Stell das Auto auf P und öffne «MeinPlayer Auto» auf der Anzeige im Auto.",
    "Such dir dort etwas aus. Serien, Filme und Sender kommen aus MeinPlayer auf diesem Handy.",
)

@Composable
internal fun PhoneScreen(store: Store, checks: List<Check>, allowed: Boolean, hint: String?, onGps: () -> Unit, onSettings: () -> Unit, onShare: () -> Unit, startWithResult: Boolean = false) = CarTheme {
    var result by rememberSaveable { mutableStateOf(startWithResult) }
    Box(Modifier.fillMaxSize().ground().safeDrawingPadding(), Alignment.TopCenter) {
        if (result) { BackHandler { result = false }; ResultPage(store, onShare) { result = false } }
        else GuidePage(store, checks, allowed, hint, onGps, onSettings) { result = true }
    }
}

@Composable
private fun Sheet(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(14.dp), content = content)

@Composable
private fun GuidePage(store: Store, checks: List<Check>, allowed: Boolean, hint: String?, onGps: () -> Unit, onSettings: () -> Unit, onResult: () -> Unit) = Sheet {
    Heading("MeinPlayer Auto")
    Body("Serien, Filme und Live-TV aus MeinPlayer auf der Anzeige in deinem geparkten Auto. Hier auf dem Handy läuft nichts.")
    checks.forEach { Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(24.dp), Alignment.Center) { if (it.good) Glyph(Sign.SEEN, accentText, 20.dp) else Glyph(Sign.MINUS, Soft, 16.dp) }; Text(it.text, Modifier.weight(1f), if (it.good) Bright else Soft, fontSize = 17.sp, lineHeight = 24.sp) } }
    Heading("So kommt sie ins Auto", small = true)
    STEPS.forEachIndexed { i, step ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${i + 1}.", Modifier.widthIn(min = 24.dp), color = accentText, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
            Text(step, color = Bright, fontSize = 17.sp, lineHeight = 24.sp)
        }
    }
    PhoneButton("Android Auto öffnen", true, onSettings)
    hint?.let { Text(it, color = accentText, fontSize = 16.sp, lineHeight = 22.sp) }
    Heading("Während der Fahrt", small = true)
    Body("Android Auto schliesst die App, sobald du losfährst. Mit dem Standort sperrt sie sich zusätzlich selbst, wenn das Auto rollt. Gelesen wird nur das Tempo, nur solange die Seite im Auto offen ist, und nichts davon wird gespeichert oder geteilt.")
    if (allowed) Text("Standort ist erlaubt, die zusätzliche Sperre ist bereit.", color = accentText, fontSize = 17.sp, lineHeight = 24.sp)
    else PhoneButton("Standort erlauben (freiwillig)", false, onGps)
    Heading("Etwas geht nicht?", small = true)
    PhoneButton(if (store.events.isEmpty()) "Bericht ansehen" else "Bericht ansehen (${store.events.size})", false, onResult)
}

@Composable
private fun ResultPage(store: Store, onShare: () -> Unit, onBack: () -> Unit) = Sheet {
    Heading("Bericht")
    if (store.events.isEmpty()) Body("Noch nichts beobachtet. Öffne die App zuerst auf der Anzeige im Auto.")
    else {
        Body("Das hat die App im Auto bemerkt. Titel, Sender und Orte stehen nicht darin.")
        PhoneButton("Bericht teilen", true, onShare)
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
    onClick, Modifier.fillMaxWidth().heightIn(min = 56.dp).then(if (main) Modifier else Modifier.background(glasses.button.brush(), CircleShape)), shape = CircleShape,
    colors = ButtonDefaults.buttonColors(if (main) accent else Color.Transparent, if (main) Night else Bright), border = if (main) null else BorderStroke(1.dp, Rim),
) { Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
