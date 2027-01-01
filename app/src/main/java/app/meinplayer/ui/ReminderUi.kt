package app.meinplayer.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.meinplayer.GADGET
import app.meinplayer.R
import app.meinplayer.Reminder
import app.meinplayer.Reminders
import app.meinplayer.graph
import app.meinplayer.rememberToast
import app.meinplayer.data.Family
import app.meinplayer.playback.Playable
import kotlinx.coroutines.delay

/** Wann etwas kommt, wie man es sagen würde: „Jetzt“, „Heute 20:15“, „Freitag 20:15“. */
internal fun moment(start: Long, end: Long, now: Long): String {
    // Einen Wochentag allein versteht jeder als den nächsten; ab einer Woche braucht es das Datum.
    val name = day(start).let { if (start > now && start - now < 6 * 86_400L) it.substringBefore(',') else it }
    return if (now in start until end) "Jetzt" else "$name ${clock(start)}"
}

/** Was rund um Erinnerungen über allem liegt: der Hinweis, die Frage nach der Erlaubnis und das Einschalten nach einem Tipp auf die Benachrichtigung. */
@Composable
fun ReminderHost(nav: NavViewModel = viewModel()) {
    val reminders = LocalContext.current.graph.reminders
    Permission(reminders)
    Wanted(reminders, nav)
    val open by reminders.banner.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp), Alignment.TopCenter) {
        // Beim Verschwinden soll noch dastehen, was dastand.
        var last by remember { mutableStateOf<Reminder?>(null) }
        val r = open.firstOrNull()
        if (r != null && last != r) last = r
        AnimatedVisibility(r != null, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) { last?.let { DueBanner(it, reminders) } }
    }
}

/** Die App ist offen: Dann sagt sie es selbst, ruhig und oben am Rand, statt eine Benachrichtigung über sich zu legen. Von allein schaltet nichts um. */
@Composable
private fun DueBanner(r: Reminder, reminders: Reminders) {
    val graph = LocalContext.current.graph
    // Beim Profilwechsel ändert sich, was davon zu lesen sein darf.
    val notes by reminders.notes.rememberPart { it.active to it.people }
    val watching by graph.player.state.rememberPart { (it.item as? Playable.Live)?.channel?.key }
    val now = rememberNow()
    val (title, text) = remember(r, notes, now) { reminders.words(r) }
    // Gehört sie jemand anderem, verriete schon der Vergleich, um welchen Sender es geht.
    val here by rememberUpdatedState(watching == r.channel && r.owner == notes.first)
    // Steht niemand mehr davor, soll der Hinweis nicht ewig über dem Bild liegen.
    LaunchedEffect(r.id) { delay(((r.start - System.currentTimeMillis() / 1000) * 1000).coerceAtLeast(0) + 120_000); if (here) reminders.hide(r) else reminders.fade(r) }
    val shape = RoundedCornerShape(RoundCard)
    val play = @Composable { m: Modifier -> if (!here) Button({ reminders.tapped(r.id) }, m.heightIn(min = 48.dp)) { Text("Einschalten", maxLines = 1) } }
    // Bei grosser Schrift bliebe neben dem Knopf nichts für den Titel übrig: Dann steht er darunter.
    val below = bigLetters
    Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, shape).border(1.dp, Hairline, shape).padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)) { Row(verticalAlignment = Alignment.CenterVertically) {
        AppIcon(R.drawable.ic_bell_on, null, Modifier.size(22.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        // Vorgelesen wird beides zusammen, sobald es erscheint.
        Column(Modifier.weight(1f).padding(horizontal = 12.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (here) "$text – du bist schon da" else text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (!below) play(Modifier)
        ActionIcon(R.drawable.ic_close, "Erinnerung schliessen") { reminders.close(r) }
    }; if (below) play(Modifier.padding(top = 4.dp, end = 12.dp).fillMaxWidth()) }
}

/** Erst bei der ersten Glocke: Da versteht jeder, wofür die Erlaubnis gut ist. */
@Composable
private fun Permission(reminders: Reminders) {
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> denied = !ok }
    val due by reminders.permit.collectAsStateWithLifecycle()
    LaunchedEffect(due) { if (due) { reminders.permitted(); if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else denied = true } }
    val settings = rememberNotificationSettings()
    if (denied) AlertDialog(
        { denied = false }, title = { Text("Gemerkt, aber leise") },
        text = { Text("Die Sendung steht bei deinen Erinnerungen. Ohne Erlaubnis für Benachrichtigungen kann sich dein $GADGET aber nur melden, solange MeinPlayer offen ist.") },
        confirmButton = { TextButton({ denied = false; settings() }) { Text("Erlauben") } }, dismissButton = { TextButton({ denied = false }) { Text("Ist gut so") } },
    )
}

@Composable
private fun rememberNotificationSettings(): () -> Unit {
    val context = LocalContext.current
    return { runCatching { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) } }
}

/**
 * Jemand hat auf „Einschalten“ getippt. Gehört die Erinnerung einem anderen Profil, führt der Weg nur über den gewohnten Wechsel, aus einem
 * Kinderprofil also über die Eltern-PIN. Gespielt wird immer im Profil, dem sie gehört, und erst dann entscheidet dessen Freigabe.
 */
@Composable
private fun Wanted(reminders: Reminders, nav: NavViewModel) {
    val wanted by reminders.wanted.collectAsStateWithLifecycle()
    // Fast immer gibt es nichts zu tun: Dann hört hier auch niemand auf Profile und Sender, die sich beim Schauen laufend ändern.
    wanted?.let { SwitchOn(it, reminders, nav) }
}

@Composable
private fun SwitchOn(r: Reminder, reminders: Reminders, nav: NavViewModel) {
    val graph = LocalContext.current.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
    val library by graph.repository.library.collectAsStateWithLifecycle()
    val toast = rememberToast()
    val owner = family.profiles.firstOrNull { it.id == r.owner } ?: return
    val active = family.active
    if (owner.id != active.id) {
        val tv by graph.player.state.rememberPart { s -> if (s.casting && s.item != null) s.device ?: "dem Fernseher" else null }
        var sure by remember(r.id) { mutableStateOf(false) }
        fun switch() { nav.reset(); graph.switchProfile(owner.id) }
        if (sure) PinSheet("Eltern-PIN", { sure = false; reminders.leaveIt() }) { sure = false; switch() }
        else AlertDialog(
            reminders::leaveIt, title = { Text(if (owner.name == Family.DEFAULT_NAME) "Profil wechseln?" else "Zu ${owner.name} wechseln?") },
            // Welche Sendung es ist, bleibt offen, solange ein Kind schaut.
            text = { Text("Diese Erinnerung gehört zu einem anderen Profil." + if (active.child) " Zum Wechseln braucht es die Eltern-PIN." else if (tv != null) " Beim Wechsel stoppt die Wiedergabe auf $tv." else "") },
            confirmButton = { TextButton({ if (active.child) sure = true else switch() }) { Text("Wechseln") } }, dismissButton = { TextButton(reminders::leaveIt) { Text("Abbrechen") } },
        )
        return
    }
    // Nach dem Start oder einem Wechsel sind die Sender dieses Profils einen Moment später da.
    val lib = library?.takeIf { it.profileId == active.id && !it.isEmpty } ?: return
    LaunchedEffect(r.id, lib) {
        val channel = lib.channelByKey[r.channel]
        when {
            r.end <= System.currentTimeMillis() / 1000 -> toast("Diese Sendung ist schon vorbei.")
            channel == null -> toast("Diesen Sender gibt es gerade nicht.")
            else -> graph.player.playLive(channel, lib.channels)
        }
        reminders.done(r)
    }
}

/** Alles, woran das Handy noch erinnern soll. */
@Composable
fun RemindersScreen(nav: NavViewModel) {
    val graph = LocalContext.current.graph
    val reminders = graph.reminders
    val notes by reminders.notes.collectAsStateWithLifecycle()
    val now = rememberNow()
    val list = remember(notes, now) { notes.coming(notes.active, now) }
    var allowed by remember { mutableStateOf(reminders.allowed()) }
    // Vielleicht kommt gerade jemand aus den Einstellungen von Android zurück.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = reminders.allowed() }
    val settings = rememberNotificationSettings()
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding()) {
        if (!allowed && list.isNotEmpty()) item(key = "erlaubnis") {
            Column(Modifier.fillMaxWidth().padding(16.dp, 8.dp).background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(RoundCard)).padding(16.dp)) {
                Text("Dein $GADGET darf sich nicht melden", style = MaterialTheme.typography.titleMedium)
                Text("Benachrichtigungen sind für MeinPlayer aus. Erinnerungen siehst du darum nur, solange die App offen ist.", Modifier.padding(top = 4.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
                Button(settings, Modifier.heightIn(min = 48.dp), colors = glassButton()) { Text("In den Einstellungen erlauben") }
            }
        }
        if (list.isEmpty()) item(key = "leer") { Message(R.drawable.ic_bell, "Noch keine Erinnerungen", "Tippe bei einer Sendung, die noch kommt, auf die Glocke. Dein $GADGET meldet sich dann kurz vor Beginn.") }
        list.groupBy { day(it.start) }.forEach { (day, all) ->
            item(key = day) { Text(day, Modifier.padding(16.dp, 18.dp, 16.dp, 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium) }
            items(all, key = { it.id }) { r ->
                Column(Modifier.animateItem()) {
                    Row(
                        Modifier.fillMaxWidth().clickable(onClickLabel = "Programm zeigen") { nav.open(Screen.Guide(r.channel, r.start)) }.heightIn(min = 64.dp).padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(clock(r.start), Modifier.padding(end = 16.dp), style = MaterialTheme.typography.labelLarge, color = quiet)
                        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                            Text(r.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(r.name, style = MaterialTheme.typography.bodyMedium, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        ActionIcon(R.drawable.ic_close, "Erinnerung an ${r.title} entfernen", tint = quiet) { reminders.remove(r.id) }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
        }
        if (list.isNotEmpty()) item(key = "wann") {
            Text("Dein $GADGET meldet sich etwa zwei Minuten vor Beginn, manchmal etwas früher. Liegt es lange unbenutzt da, kann es sich auch verspäten.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
        }
    }
}
