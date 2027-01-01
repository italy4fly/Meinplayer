package app.meinplayer.spielen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.KeepAwake
import app.meinplayer.R
import app.meinplayer.data.Profile
import app.meinplayer.graph
import app.meinplayer.spiel.NARRATOR
import app.meinplayer.spiel.rememberVoiceBox
import app.meinplayer.ui.AppIcon
import app.meinplayer.ui.Entry
import app.meinplayer.ui.Feel
import app.meinplayer.ui.GlassSheet
import app.meinplayer.ui.Group
import app.meinplayer.ui.Hairline
import app.meinplayer.ui.LocalBelow
import app.meinplayer.ui.PinSheet
import app.meinplayer.ui.RoundCard
import app.meinplayer.ui.RoundStage
import app.meinplayer.ui.SlimSlider
import app.meinplayer.ui.Toggle
import app.meinplayer.ui.pressable
import app.meinplayer.ui.quietAccent
import app.meinplayer.ui.rememberParentGate
import app.meinplayer.ui.rememberTouch
import app.meinplayer.ui.whileSeen

/** Je Spiel eine grosse Karte. Ein Bild und ein Tipp, zu lesen braucht hier niemand etwas. */
@Composable
internal fun GamePage(room: GameRoom) {
    val context = LocalContext.current
    val touch = rememberTouch()
    val family by context.graph.user.family.collectAsStateWithLifecycle()
    val kid = family.active
    val time = room.allotment(kid.id)
    val twice by room.desk.open.collectAsStateWithLifecycle()
    var asking by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val games = room.games.filter { it.id !in time.hidden }
    // Ein einzelnes Spiel steht gross in der Mitte, mehrere teilen sich den Platz.
    LazyVerticalGrid(
        if (games.size == 1) GridCells.Fixed(1) else GridCells.Adaptive(300.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp + LocalBelow.current), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        item("radio", { GridItemSpan(maxLineSpan) }) { RadioCard(room, kid.id, time.over) }
        items(games, key = { it.id }) { game -> Box(Modifier.fillMaxWidth(), Alignment.TopCenter) { GameCard(game, time.sleeps(game), twice.any { it.kid == kid.id && it.game == game.id }) { touch(Feel.SNAP); room.open(context, game) } } }
        // Ohne PIN gäbe sich das Kind die Zeit selbst.
        if (time.over && family.pin != null) item("eltern", { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth(), Alignment.Center) { TextButton({ asking = true }) { Text(PARENTS, color = MaterialTheme.colorScheme.onSurfaceVariant) } } }
    }
    if (asking) PinSheet("Eltern-PIN", { asking = false }) { asking = false; more = true }
    if (more) MoreSheet(room, kid) { more = false }
}

/** @param second Es gibt noch einen zweiten Stand, die Eltern haben noch nicht gewählt. */
@Composable
private fun GameCard(game: Game, asleep: Boolean, second: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(RoundStage)
    Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().pressable(shape, onClick = onClick).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Hairline, shape).semantics(mergeDescendants = true) { }) {
        Image(painterResource(if (asleep) game.night else game.day), null, Modifier.fillMaxWidth().aspectRatio(16f / 9f), contentScale = ContentScale.Crop)
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(game.title, style = MaterialTheme.typography.headlineSmall)
                Text(if (asleep) game.asleep else game.line, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (second) Text(SECOND, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium)
            }
            // Schläft die Stadt, darf man noch hineinschauen, aber nichts lockt mehr.
            if (!asleep) Box(Modifier.size(64.dp).background(MaterialTheme.colorScheme.primary, CircleShape), Alignment.Center) { AppIcon(R.drawable.ic_play, null, Modifier.size(36.dp), MaterialTheme.colorScheme.onPrimary) }
        }
    }
}

/** Das Radio über den Spielen: Ein Tipp irgendwo darauf schaltet es ein und aus, die runden Bilder wechseln den Sender. */
@Composable
private fun RadioCard(room: GameRoom, kid: String, night: Boolean) {
    val rules by room.radio.rules.kids.whileSeen()
    val stand by room.radio.stand.whileSeen()
    val look = RadioLook(rules[kid].orDefault(), stand, night)
    if (look.rule.stations.isEmpty()) return
    // Geht der Bildschirm von selbst aus, ist die App nicht mehr zu sehen und das Radio still. Wer zuhört, tippt aber nichts an.
    if (look.on) KeepAwake()
    val touch = rememberTouch()
    val shape = RoundedCornerShape(RoundStage)
    BoxWithConstraints(Modifier.fillMaxWidth(), Alignment.TopCenter) {
        // Drei Bilder und das Radio brauchen mehr Platz als zwei. Auf schmalen Handys stehen sie darum unter ihm.
        val count = look.rule.stations.size.let { if (it > 1) it else 0 }; val wide = maxWidth >= if (count > 2) 700.dp else 560.dp
        val row = 118.dp + 88.dp * count; val under = !wide && maxWidth < row
        val scene: @Composable (Modifier) -> Unit = { m ->
            Box(m) {
                Meadow(look.station, night, Modifier.matchParentSize())
                val face = @Composable { Box(Modifier.size(if (wide) 112.dp else 98.dp)) { RadioFace(look.tune, Modifier.matchParentSize()) } }
                val signs = @Composable { m: Modifier, how: Arrangement.Horizontal -> if (count > 0) Row(m, how) { look.rule.stations.forEach { s -> StationButton(s, look.on && s == look.station, night) { if (!night) { touch(Feel.SNAP); room.radio.tap(s) } } } } }
                if (under) Column(Modifier.fillMaxSize().padding(horizontal = 6.dp), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) { face(); signs(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) }
                else Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) { face(); signs(Modifier, Arrangement.spacedBy(if (wide) 10.dp else 4.dp)) }
            }
        }
        val words: @Composable (Modifier) -> Unit = { m ->
            Row(m.padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
                    Text(look.title, style = MaterialTheme.typography.headlineSmall)
                    Text(look.line, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!night) Box(Modifier.size(64.dp).background(MaterialTheme.colorScheme.primary, CircleShape), Alignment.Center) { AppIcon(if (look.on) R.drawable.ic_stop else R.drawable.ic_play, if (look.on) "Radio aus" else "Radio an", Modifier.size(36.dp), MaterialTheme.colorScheme.onPrimary) }
            }
        }
        val card = Modifier.fillMaxWidth().pressable(shape) { if (!night) { touch(Feel.SNAP); room.radio.toggle() } }.background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Hairline, shape)
        if (wide) Row(card.heightIn(min = 148.dp).height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) { scene(Modifier.weight(if (count > 2) 1.4f else 1f).fillMaxHeight()); words(Modifier.weight(1f)) }
        else Column(card) { scene(Modifier.fillMaxWidth().height(if (under) 226.dp else 148.dp)); words(Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun StationButton(station: Station, on: Boolean, night: Boolean, onClick: () -> Unit) = Column(Modifier.pressable(RoundedCornerShape(RoundCard), onClick = onClick).semantics { contentDescription = station.name; selected = on; role = Role.Button }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Canvas(Modifier.size(76.dp).clip(CircleShape).border(if (on) 5.dp else 3.dp, if (on) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = if (night) .35f else .9f), CircleShape)) { stationPicture(station, night) }
    Text(station.name, Modifier.clearAndSetSemantics { }.padding(top = 3.dp).background(Color(0x99101828), CircleShape).padding(horizontal = 6.dp, vertical = 1.dp), Color.White, fontSize = with(LocalDensity.current) { 11.dp.toSp() }, style = MaterialTheme.typography.labelSmall, softWrap = false)
}

/** Für Eltern. Ohne Kinderprofil gibt es hier nichts zu regeln, und darum auch nichts zu sehen. */
@Composable
internal fun GameSettings(room: GameRoom) {
    val graph = LocalContext.current.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
    if (family.children.isEmpty() || family.active.child) return
    val gate = rememberParentGate()
    val rules by room.radio.rules.kids.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<Profile?>(null) }
    var voice by remember { mutableStateOf(false) }
    var tuning by remember { mutableStateOf<Profile?>(null) }
    val desk = room.desk
    val book by room.time.book.collectAsStateWithLifecycle()
    val choices by desk.open.collectAsStateWithLifecycle(); val kept by desk.kept.collectAsStateWithLifecycle()
    val lagging by desk.lagging.collectAsStateWithLifecycle(); val stuck by desk.stuck.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf<Pair<Profile, String>?>(null) }
    var keeping by remember { mutableStateOf(false) }
    fun kid(id: String) = family.children.firstOrNull { it.id == id }
    Group("Spielen") {
        // Was auf eine Antwort wartet, steht zuoberst.
        // Zählt noch ein Gerät für sich, wartet die Frage: Seine Zeit kennt hier niemand.
        if (family.link != null && lagging.isEmpty()) family.children.filter { it.id in book.ask }.forEach { kid -> TogetherNotice(kid, room.allotment(kid.id).limit, { gate { room.time.agree(kid.id) } }) { gate { open = kid } } }
        choices.forEach { c -> kid(c.kid)?.let { kid -> Entry(openTitle(kid.name, c.cards.size), openText(c.game, c.cards.size)) { gate { choosing = kid to c.game } } } }
        family.children.forEach { kid -> Entry("Spielzeit für ${kid.name}", room.summary(kid.id)) { gate { open = kid } }; Entry("Kinderradio für ${kid.name}", rules[kid.id].orDefault().summary(room.allotment(kid.id).limit > 0 && kid.id !in book.away)) { gate { tuning = kid } } }
        if (kept.isNotEmpty()) Entry(KEPT, keptLine(kept.sumOf { it.cards.size })) { gate { keeping = true } }
        Entry(VOICE, VOICE_LINE) { gate { voice = true } }
        (listOf(lagging(lagging).takeIf { it.isNotEmpty() && family.link != null }) + stuck.map { s -> kid(s.kid)?.let { s.text(it.name) } }).filterNotNull().forEach { Text(it, Modifier.padding(16.dp, 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (family.pin == null) Text(NO_PIN, Modifier.padding(16.dp, 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    open?.let { kid -> TimeSheet(room, kid) { open = null } }
    tuning?.let { kid -> RadioSheet(room, kid) { tuning = null } }
    if (voice) VoiceSheet { voice = false }
    choosing?.let { (kid, game) -> ChoiceSheet(desk, kid, game) { choosing = null } }
    if (keeping) KeptSheet(desk, family.children) { keeping = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoiceSheet(onClose: () -> Unit) = GlassSheet(onClose, rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    val box = rememberVoiceBox(); val context = LocalContext.current; val count = box.count
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Text(VOICE, Modifier.padding(24.dp, 4.dp), style = MaterialTheme.typography.titleLarge)
        if (count != null || box.narrator) Text(if (count == 0 && !box.narrator) NO_VOICE else VOICE_TEXT, Modifier.padding(24.dp, 4.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
        if (box.narrator) VoiceRow(STORYTELLER, box.chosen == NARRATOR, box::narrate)
        repeat(count ?: 0) { i -> VoiceRow("Stimme ${i + 1}", box.chosen == i) { box.choose(i) } }
        box.more?.let { page ->
            HorizontalDivider(Modifier.padding(24.dp, 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(Modifier.fillMaxWidth().clickable { load(context, page) }.heightIn(min = 64.dp).padding(24.dp, 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                AppIcon(R.drawable.ic_download, null, tint = quiet)
                Column { Text(MORE_VOICES, style = MaterialTheme.typography.bodyLarge); Text(MORE_VOICES_TEXT, style = MaterialTheme.typography.bodyMedium, color = quiet) }
            }
        }
    }
}

@Composable
private fun VoiceRow(name: String, chosen: Boolean, onChoose: () -> Unit) = Row(Modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton, onClick = onChoose).heightIn(min = 64.dp).padding(24.dp, 6.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    RadioButton(chosen, null); Text(name, style = MaterialTheme.typography.bodyLarge)
}

/** Mit anderen Geräten verbunden? */
@Composable
private fun linked() = LocalContext.current.graph.user.family.collectAsStateWithLifecycle().value.link != null

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeSheet(room: GameRoom, kid: Profile, onClose: () -> Unit) = GlassSheet(onClose, rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    val time = room.allotment(kid.id); val linked = linked(); val here = room.time.here(kid.id)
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
        // Für ein einzelnes Gerät sagt der Regler schon alles.
        if (time.limit > 0 && (linked || !here)) {
            HorizontalDivider(Modifier.padding(24.dp, 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Column(Modifier.padding(horizontal = 8.dp)) { Toggle(HERE, if (linked) HERE_TEXT else null, here) { room.time.here(kid.id, it) } }
        }
        if (time.limit > 0) room.games.filter { it.choosable }.forEach { game ->
            HorizontalDivider(Modifier.padding(24.dp, 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            val on = game.id !in time.hidden
            Column(Modifier.padding(horizontal = 8.dp)) {
                Toggle(shown(game), null, on) { room.time.show(kid.id, game.id, it) }
                if (on) Toggle(counted(game), FREE_TEXT, game.id !in time.free) { room.time.count(kid.id, game.id, it) }
            }
        }
        Text(rules(linked), Modifier.padding(24.dp, 12.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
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
            Allotment.place(chosen) / Allotment.SPAN, { chosen = Allotment.at(it * Allotment.SPAN) }, "Spielzeit am Tag", Modifier.padding(top = 8.dp).semantics { stateDescription = choice(chosen) }, reach = 48.dp, ticks = TENS, marks = SCALE.map { Allotment.place(it) / Allotment.SPAN },
        ) { if (chosen != limit) onSet(chosen) }
        // Der Griff bleibt mit seiner Mitte zehn Punkte vom Rand weg, die Skala darum auch.
        Layout({ SCALE.forEach { Text(if (it > Allotment.MOST) "∞" else "$it", style = MaterialTheme.typography.labelMedium, color = quiet) } }, Modifier.fillMaxWidth().clearAndSetSemantics { }) { marks, room ->
            val all = marks.map { it.measure(Constraints()) }; val edge = 10.dp.roundToPx(); val wide = room.maxWidth - 2 * edge
            layout(room.maxWidth, all.maxOf { it.height }) { all.forEachIndexed { i, m -> m.place(edge + (wide * Allotment.place(SCALE[i]) / Allotment.SPAN).toInt() - m.width / 2, 0) } }
        }
    }
}
private val SCALE = listOf(0, 60, 120, 180, Allotment.MOST, Allotment.ALL)
/** Ein feiner Strich für jede Zehnerstufe dazwischen. */
private val TENS = (0..Allotment.MOST step 10).filter { it !in SCALE }.map { Allotment.place(it) / Allotment.SPAN }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RadioSheet(room: GameRoom, kid: Profile, onClose: () -> Unit) = GlassSheet(onClose, rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    val rules by room.radio.rules.kids.collectAsStateWithLifecycle()
    val rule = rules[kid.id].orDefault(); val lagging by room.desk.lagging.collectAsStateWithLifecycle()
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Text("Kinderradio für ${kid.name}", Modifier.padding(24.dp, 4.dp), style = MaterialTheme.typography.titleLarge)
        Column(Modifier.padding(horizontal = 8.dp)) {
            Toggle("Kinderradio", RADIO_TEXT, rule.on) { on -> room.radio.rules.change(kid.id) { it.copy(on = on) } }
            if (rule.on) STATIONS.forEach { s -> Toggle(s.name, null, s.id !in rule.off) { on -> room.radio.rules.change(kid.id) { it.allow(s, on) } } }
        }
        Text(radioRules(linked(), lagging), Modifier.padding(24.dp, 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
