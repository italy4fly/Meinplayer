package app.meinplayer.spielen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.data.Profile
import app.meinplayer.graph
import app.meinplayer.spiel.NARRATOR
import app.meinplayer.spiel.rememberVoiceBox
import app.meinplayer.tv.EdgeX
import app.meinplayer.tv.EdgeY
import app.meinplayer.tv.Entry
import app.meinplayer.tv.FocusArea
import app.meinplayer.tv.Group
import app.meinplayer.tv.Middle
import app.meinplayer.tv.Part
import app.meinplayer.tv.RailWidth
import app.meinplayer.tv.TvCard
import app.meinplayer.tv.TvDialog
import app.meinplayer.tv.TvEntry
import app.meinplayer.tv.quiet
import app.meinplayer.tv.rememberTvGate
import app.meinplayer.ui.AppIcon

/** Je Spiel eine grosse Karte nebeneinander. Ein Druck auf OK genügt. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GamePage(room: GameRoom) {
    val context = LocalContext.current
    val time = room.allotment(context.graph.user.active.id)
    val group = remember { Group() }.apply { entry = "spiel/${room.games.first().id}" }
    Entry(group.entry)
    // Zwei Karten sind ganz zu sehen und die nächste zur Hälfte, damit niemand ein Spiel suchen muss.
    val wide = if (room.games.size == 1) 560.dp else 316.dp
    Column(Modifier.fillMaxSize().padding(top = EdgeY, bottom = EdgeY), Arrangement.Center) {
        FocusArea(group) { area ->
            // Ein einzelnes Spiel steht in der Mitte, mehrere ziehen durch. Die gewählte Karte rückt zur Mitte, so ist auch die letzte samt Rahmen ganz zu sehen.
            CompositionLocalProvider(LocalBringIntoViewSpec provides Middle) {
                LazyRow(area.fillMaxWidth(), contentPadding = PaddingValues(start = RailWidth + 28.dp, end = EdgeX, top = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally)) {
                    items(room.games, key = { it.id }) { game ->
                        Column(Modifier.width(wide)) {
                            TvCard("spiel/${game.id}", Modifier.size(wide, wide * 9 / 16).semantics { contentDescription = game.title }, onClick = { room.open(context, game) }) {
                                Image(painterResource(if (time.over) game.night else game.day), null, Modifier.matchParentSize(), Alignment.Center, ContentScale.Crop)
                            }
                            Text(game.title, Modifier.padding(start = 4.dp, top = 26.dp), style = MaterialTheme.typography.headlineMedium)
                            Text(if (time.over) game.asleep else game.line, Modifier.padding(start = 4.dp, top = 4.dp), style = MaterialTheme.typography.titleMedium, color = quiet)
                        }
                    }
                }
            }
        }
    }
}

/** Für Eltern. Ohne Kinderprofil gibt es hier nichts zu regeln, und darum auch nichts zu sehen. */
@Composable
internal fun GameSettings(room: GameRoom) {
    val graph = LocalContext.current.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
    if (family.children.isEmpty() || family.active.child) return
    val gate = rememberTvGate()
    var open by remember { mutableStateOf<Profile?>(null) }
    var voice by remember { mutableStateOf(false) }
    Part("Spielen")
    family.children.forEach { kid -> TvEntry("spielzeit/${kid.id}", "Spielzeit für ${kid.name}", room.allotment(kid.id).summary()) { gate { open = kid } } }
    Text(RULES + if (family.pin == null) " $NO_PIN" else "", Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = quiet)
    TvEntry("spielstimme", VOICE, VOICE_LINE) { gate { voice = true } }
    if (voice) VoiceDialog { voice = false }
    open?.let { kid ->
        val time = room.allotment(kid.id)
        TvDialog("regler", { open = null }) {
            Text("Spielzeit für ${kid.name}", Modifier.padding(start = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
            if (time.limit > 0) TvEntry("zugabe", TEN, TEN_TEXT, icon = R.drawable.ic_timer) { open = null; room.time.tenMore(kid.id) }
            TimeSlider(time.limit, { room.time.limit(kid.id, it) }) { open = null }
        }
    }
}

/** Links weniger, rechts mehr, OK schliesst. Gespeichert wird beim Loslassen der Taste, damit gehaltene Tasten flüssig laufen. */
@Composable
private fun TimeSlider(limit: Int, onSet: (Int) -> Unit, onClose: () -> Unit) {
    var chosen by remember(limit) { mutableIntStateOf(limit) }
    val save by rememberUpdatedState { if (chosen != limit) onSet(chosen) }
    DisposableEffect(Unit) { onDispose { save() } }
    TvEntry("regler", "Jeden Tag: ${choice(chosen)}", if (chosen == 0) OFF_TEXT else if (chosen >= Allotment.ALL) FREE_TEXT else "Mit links und rechts einstellen", Modifier.onPreviewKeyEvent { e ->
        val up = when (e.key) { Key.DirectionRight -> true; Key.DirectionLeft -> false; else -> return@onPreviewKeyEvent false }
        if (e.type == KeyEventType.KeyDown) chosen = Allotment.next(chosen, up) else save()
        true
    }) { save(); onClose() }
    val full = MaterialTheme.colorScheme.primary
    Canvas(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp).fillMaxWidth().height(16.dp)) {
        val r = size.height / 2; val x = r + (size.width - 2 * r) * Allotment.place(chosen) / Allotment.SPAN; val thick = 5.dp.toPx()
        drawLine(Color.White.copy(alpha = .22f), Offset(r, r), Offset(size.width - r, r), thick, StrokeCap.Round); drawLine(full, Offset(r, r), Offset(x, r), thick, StrokeCap.Round); drawCircle(full, r, Offset(x, r))
    }
    Row(Modifier.fillMaxWidth().padding(16.dp, 6.dp), Arrangement.SpaceBetween) { listOf("Aus", "Uneingeschränkt").forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = quiet) } }
}

/** Bleibt nach jeder Wahl offen: So lassen sich die Stimmen nacheinander anhören. */
@Composable
private fun VoiceDialog(onClose: () -> Unit) {
    val box = rememberVoiceBox(); val context = LocalContext.current; val told = box.chosen == NARRATOR
    // Die Erzählerin steht sofort bereit, die Stimmen des Geräts kommen nach, sobald es sie nennt.
    val count = box.count ?: if (told) 0 else return
    TvDialog(remember { if (told) "erzaehlerin" else if (count > 0) "stimme${box.chosen}" else if (box.narrator) "erzaehlerin" else "laden" }, onClose) {
        Text(VOICE, Modifier.padding(start = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleLarge)
        Text(if (count == 0 && !box.narrator) NO_VOICE else VOICE_TEXT, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
        @Composable fun voice(key: String, name: String, i: Int, choose: () -> Unit) = TvEntry(key, name, selected = box.chosen == i, trailing = { if (box.chosen == i) AppIcon(R.drawable.ic_check, "Ausgewählt") }, onClick = choose)
        if (box.narrator) voice("erzaehlerin", STORYTELLER, NARRATOR, box::narrate)
        repeat(count) { i -> voice("stimme$i", "Stimme ${i + 1}", i) { box.choose(i) } }
        val page = box.more
        if (page != null) TvEntry("laden", MORE_VOICES, MORE_VOICES_TEXT, icon = R.drawable.ic_download) { load(context, page) }
        else if (count == 0 && !box.narrator) TvEntry("laden", "Schliessen", onClick = onClose)
    }
}
