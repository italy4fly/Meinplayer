package app.meinplayer.spielen

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.data.Profile
import app.meinplayer.graph
import app.meinplayer.spiel.rememberVoiceBox
import app.meinplayer.ui.AppIcon
import app.meinplayer.ui.Entry
import app.meinplayer.ui.Feel
import app.meinplayer.ui.GlassSheet
import app.meinplayer.ui.Group
import app.meinplayer.ui.Hairline
import app.meinplayer.ui.LocalBelow
import app.meinplayer.ui.RoundStage
import app.meinplayer.ui.SlimSlider
import app.meinplayer.ui.pressable
import app.meinplayer.ui.Toggle
import app.meinplayer.ui.quietAccent
import app.meinplayer.ui.rememberParentGate
import app.meinplayer.ui.rememberTouch

/** Je Spiel eine grosse Karte. Ein Bild und ein Tipp, zu lesen braucht hier niemand etwas. */
@Composable
internal fun GamePage(room: GameRoom) {
    val context = LocalContext.current
    val touch = rememberTouch()
    val time = room.allotment(context.graph.user.active.id)
    val games = room.games.filter { it.id !in time.hidden }
    // Ein einzelnes Spiel steht gross in der Mitte, mehrere teilen sich den Platz.
    LazyVerticalGrid(
        if (games.size == 1) GridCells.Fixed(1) else GridCells.Adaptive(300.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp + LocalBelow.current), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        items(games, key = { it.id }) { game -> Box(Modifier.fillMaxWidth(), Alignment.TopCenter) { GameCard(game, time.sleeps(game)) { touch(Feel.SNAP); room.open(context, game) } } }
    }
}

@Composable
private fun GameCard(game: Game, asleep: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(RoundStage)
    Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().pressable(shape, onClick = onClick).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Hairline, shape).semantics(mergeDescendants = true) { }) {
        Image(painterResource(if (asleep) game.night else game.day), null, Modifier.fillMaxWidth().aspectRatio(16f / 9f), contentScale = ContentScale.Crop)
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(game.title, style = MaterialTheme.typography.headlineSmall)
                Text(if (asleep) game.asleep else game.line, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Schläft die Stadt, darf man noch hineinschauen, aber nichts lockt mehr.
            if (!asleep) Box(Modifier.size(64.dp).background(MaterialTheme.colorScheme.primary, CircleShape), Alignment.Center) { AppIcon(R.drawable.ic_play, null, Modifier.size(36.dp), MaterialTheme.colorScheme.onPrimary) }
        }
    }
}

/** Für Eltern. Ohne Kinderprofil gibt es hier nichts zu regeln, und darum auch nichts zu sehen. */
@Composable
internal fun GameSettings(room: GameRoom) {
    val graph = LocalContext.current.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
    if (family.children.isEmpty() || family.active.child) return
    val gate = rememberParentGate()
    var open by remember { mutableStateOf<Profile?>(null) }
    var voice by remember { mutableStateOf(false) }
    Group("Spielen")
    family.children.forEach { kid -> Entry("Spielzeit für ${kid.name}", room.allotment(kid.id).summary()) { gate { open = kid } } }
    Entry(VOICE, VOICE_LINE) { gate { voice = true } }
    if (family.pin == null) Text(NO_PIN, Modifier.padding(16.dp, 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    open?.let { kid -> TimeSheet(room, kid) { open = null } }
    if (voice) VoiceSheet { voice = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoiceSheet(onClose: () -> Unit) = GlassSheet(onClose, rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    val box = rememberVoiceBox(); val context = LocalContext.current; val count = box.count
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Text(VOICE, Modifier.padding(24.dp, 4.dp), style = MaterialTheme.typography.titleLarge)
        if (count != null) Text(if (count == 0) NO_VOICE else VOICE_TEXT, Modifier.padding(24.dp, 4.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
        repeat(count ?: 0) { i ->
            Row(Modifier.fillMaxWidth().selectable(box.chosen == i, role = Role.RadioButton) { box.choose(i) }.heightIn(min = 64.dp).padding(24.dp, 6.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                RadioButton(box.chosen == i, null); Text("Stimme ${i + 1}", style = MaterialTheme.typography.bodyLarge)
            }
        }
        box.more?.let { page ->
            HorizontalDivider(Modifier.padding(24.dp, 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(Modifier.fillMaxWidth().clickable { load(context, page) }.heightIn(min = 64.dp).padding(24.dp, 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                AppIcon(R.drawable.ic_download, null, tint = quiet)
                Column { Text(MORE_VOICES, style = MaterialTheme.typography.bodyLarge); Text(MORE_VOICES_TEXT, style = MaterialTheme.typography.bodyMedium, color = quiet) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeSheet(room: GameRoom, kid: Profile, onClose: () -> Unit) = GlassSheet(onClose, rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    val time = room.allotment(kid.id)
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Text("Spielzeit für ${kid.name}", Modifier.padding(24.dp, 4.dp), style = MaterialTheme.typography.titleLarge)
        if (time.limit > 0) {
            Row(Modifier.fillMaxWidth().clickable { room.time.tenMore(kid.id); onClose() }.padding(24.dp, 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                AppIcon(R.drawable.ic_timer, null, tint = quiet)
                Column { Text(TEN, style = MaterialTheme.typography.bodyLarge); Text(TEN_TEXT, style = MaterialTheme.typography.bodyMedium, color = quiet) }
            }
            HorizontalDivider(Modifier.padding(24.dp, 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
        Text("Jeden Tag", Modifier.padding(24.dp, 8.dp), style = MaterialTheme.typography.labelLarge, color = quietAccent)
        TimeSlider(time.limit) { room.time.limit(kid.id, it) }
        if (time.limit > 0) room.games.filter { it.choosable }.forEach { game ->
            HorizontalDivider(Modifier.padding(24.dp, 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            val on = game.id !in time.hidden
            Column(Modifier.padding(horizontal = 8.dp)) {
                Toggle(shown(game), null, on) { room.time.show(kid.id, game.id, it) }
                if (on) Toggle(counted(game), FREE_TEXT, game.id !in time.free) { room.time.count(kid.id, game.id, it) }
            }
        }
        Text(RULES, Modifier.padding(24.dp, 12.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
    }
}

/** Von „Aus“ über 240 Minuten bis „Uneingeschränkt“. Gespeichert wird erst beim Loslassen, damit unterwegs kein Zwischenstand gilt. */
@Composable
private fun TimeSlider(limit: Int, onSet: (Int) -> Unit) {
    var chosen by remember(limit) { mutableIntStateOf(limit) }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.padding(horizontal = 24.dp)) {
        Text(choice(chosen), style = MaterialTheme.typography.headlineMedium)
        Text(if (chosen == 0) OFF_TEXT else if (chosen >= Allotment.ALL) LIMITLESS_TEXT else "am Tag", style = MaterialTheme.typography.bodyMedium, color = quiet)
        SlimSlider(
            Allotment.place(chosen) / Allotment.SPAN, { chosen = Allotment.at(it * Allotment.SPAN) }, "Spielzeit am Tag", Modifier.padding(top = 8.dp).semantics { stateDescription = choice(chosen) }, reach = 48.dp,
        ) { if (chosen != limit) onSet(chosen) }
        // Der Griff bleibt mit seiner Mitte zehn Punkte vom Rand weg, die Skala darum auch.
        Layout({ SCALE.forEach { Text(if (it > Allotment.MOST) "∞" else "$it", style = MaterialTheme.typography.labelMedium, color = quiet) } }, Modifier.fillMaxWidth().clearAndSetSemantics { }) { marks, room ->
            val all = marks.map { it.measure(Constraints()) }; val edge = 10.dp.roundToPx(); val wide = room.maxWidth - 2 * edge
            layout(room.maxWidth, all.maxOf { it.height }) { all.forEachIndexed { i, m -> m.place(edge + (wide * Allotment.place(SCALE[i]) / Allotment.SPAN).toInt() - m.width / 2, 0) } }
        }
    }
}
private val SCALE = listOf(0, 60, 120, 180, Allotment.MOST, Allotment.ALL)
