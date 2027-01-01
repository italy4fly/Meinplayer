package app.meinplayer.spielen

import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import app.meinplayer.ui.rail
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.KeepAwake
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
import app.meinplayer.tv.Pivot
import app.meinplayer.tv.RailWidth
import app.meinplayer.tv.TvButton
import app.meinplayer.tv.TvCard
import app.meinplayer.tv.TvDialog
import app.meinplayer.tv.TvEntry
import app.meinplayer.tv.TvPin
import app.meinplayer.tv.TvToggle
import app.meinplayer.tv.quiet
import app.meinplayer.tv.rememberTvGate
import app.meinplayer.tv.shape
import app.meinplayer.ui.AppIcon
import app.meinplayer.ui.whileSeen

/** Je Spiel eine grosse Karte nebeneinander. Ein Druck auf OK genügt. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GamePage(room: GameRoom) {
    val context = LocalContext.current
    val family by context.graph.user.family.collectAsStateWithLifecycle()
    val kid = family.active
    val time = room.allotment(kid.id)
    val twice by room.desk.open.collectAsStateWithLifecycle()
    val second = twice.filter { c -> c.kid == kid.id && room.games.any { it.id == c.game } }.map { it.game }
    // Ohne PIN gäbe sich das Kind die Zeit selbst.
    val parents = time.over && family.pin != null
    var asking by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val group = remember { Group() }.apply { entry = "spiel/${room.games.first().id}" }
    Entry(group.entry)
    // Zwei Karten sind ganz zu sehen und die nächste zur Hälfte, damit niemand ein Spiel suchen muss.
    val below = parents || second.isNotEmpty()
    // Mit grosser Schrift gibt das Bild dem Text darunter Platz ab.
    val large = (LocalDensity.current.fontScale - 1).coerceIn(0f, .6f)
    val wide = if (room.games.size == 1) 560.dp else if (below || time.over && large > 0) 230.dp else (316 - 120 * large).dp
    // Mit grosser Schrift passt am Abend nicht alles darunter. Die Karte mit dem Rahmen rückt dann weit hinauf, so ist auch ihr Text ganz zu sehen.
    val high = with(LocalDensity.current) { remember(density) { Pivot(60.dp.toPx()) } }
    CompositionLocalProvider(LocalBringIntoViewSpec provides high) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = EdgeY, bottom = EdgeY), Arrangement.Center) {
        RadioRow(room, kid.id, time.over)
        FocusArea(group) { area ->
            // Ein einzelnes Spiel steht in der Mitte, mehrere ziehen durch. Die gewählte Karte rückt zur Mitte, so ist auch die letzte samt Rahmen ganz zu sehen.
            CompositionLocalProvider(LocalBringIntoViewSpec provides Middle) {
                LazyRow(area.fillMaxWidth(), contentPadding = PaddingValues(start = RailWidth + 28.dp, end = EdgeX, top = 18.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally)) {
                    items(room.games, key = { it.id }) { game ->
                        Column(Modifier.width(wide)) {
                            TvCard("spiel/${game.id}", Modifier.size(wide, wide * 9 / 16).semantics { contentDescription = game.title }, onClick = { room.open(context, game) }) {
                                Image(painterResource(if (time.over) game.night else game.day), null, Modifier.matchParentSize(), Alignment.Center, ContentScale.Crop)
                            }
                            Text(game.title, Modifier.padding(start = 4.dp, top = if (below) 16.dp else 26.dp), style = MaterialTheme.typography.headlineMedium)
                            Text(if (time.over) game.asleep else game.line, Modifier.padding(start = 4.dp, top = 4.dp), style = MaterialTheme.typography.titleMedium, color = quiet)
                        }
                    }
                }
            }
        }
        if (below) {
            val last = remember { Group() }.apply { entry = "eltern" }
            FocusArea(last) { area ->
                Row(area.fillMaxWidth().padding(start = RailWidth + 28.dp, end = EdgeX, top = 14.dp), Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                    if (parents) TvButton(PARENTS, "eltern", icon = R.drawable.ic_timer) { asking = true }
                    if (second.isNotEmpty()) Text(second(second), Modifier.weight(1f, false), style = MaterialTheme.typography.bodyLarge, color = quiet)
                }
            }
        }
    } }
    if (asking) TvPin("Eltern-PIN", { asking = false }) { asking = false; more = true }
    if (more) MoreDialog(room, kid) { more = false }
}

/** Das Radio über den Spielen: OK schaltet es ein und aus, die Bilder daneben wechseln den Sender. */
@Composable
private fun RadioRow(room: GameRoom, kid: String, night: Boolean) {
    val rules by room.radio.rules.kids.whileSeen()
    val stand by room.radio.stand.whileSeen()
    val look = RadioLook(rules[kid].orDefault(), stand, night)
    if (look.rule.stations.isEmpty()) return
    // Geht der Bildschirm von selbst aus, ist die App nicht mehr zu sehen und das Radio still. Wer zuhört, tippt aber nichts an.
    if (look.on) KeepAwake()
    val group = remember { Group() }.apply { entry = "radio/an" }
    // Neben drei Sendern bliebe dem langen Satz am Abend mit grosser Schrift nur eine schmale Spalte. Darunter genügt ihm eine Zeile.
    val under = night && look.rule.stations.size > 1 && LocalDensity.current.fontScale > 1
    FocusArea(group) { area -> Column(area.fillMaxWidth().padding(start = RailWidth + 28.dp, end = EdgeX, top = 10.dp, bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally)) {
            TvCard("radio/an", Modifier.size(210.dp, 104.dp).semantics { contentDescription = if (look.on) "Radio aus" else "Radio an" }, onClick = { room.radio.toggle() }) {
                Meadow(look.station, night, Modifier.matchParentSize())
                Row(Modifier.matchParentSize(), Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                    Box(Modifier.size(92.dp)) { RadioFace(look.tune, Modifier.matchParentSize()) }
                    if (!night) Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.primary, CircleShape), Alignment.Center) { AppIcon(if (look.on) R.drawable.ic_stop else R.drawable.ic_play, null, Modifier.size(28.dp), MaterialTheme.colorScheme.onPrimary) }
                }
            }
            if (look.rule.stations.size > 1) look.rule.stations.forEach { s ->
                val on = look.on && s == look.station
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TvCard("radio/${s.id}", Modifier.size(104.dp).semantics { contentDescription = s.name }, onClick = { room.radio.tap(s) }) { focused ->
                        Canvas(Modifier.matchParentSize()) { stationPicture(s, night) }
                        // Wer noch nicht liest, sieht am Rahmen, welcher Sender spielt.
                        if (on && !focused) Box(Modifier.matchParentSize().border(4.dp, MaterialTheme.colorScheme.primary, shape))
                    }
                    Text(s.name, Modifier.padding(top = 6.dp), if (on) MaterialTheme.colorScheme.primary else quiet, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
            // Immer gleich breit: Sonst rutschten die Bilder bei jedem neuen Satz zur Seite.
            if (!under) Column(Modifier.width(230.dp).heightIn(min = 104.dp).padding(start = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.Center) {
                Text(look.title, style = MaterialTheme.typography.headlineSmall)
                Text(look.line, Modifier.padding(top = 4.dp), color = quiet, style = MaterialTheme.typography.titleMedium)
            }
        }
        if (under) Row(Modifier.fillMaxWidth().padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
            Text(look.title, Modifier.alignByBaseline(), style = MaterialTheme.typography.headlineSmall)
            Text(look.line, Modifier.weight(1f, false).alignByBaseline(), color = quiet, style = MaterialTheme.typography.titleMedium)
        }
    } }
}

/** Für Eltern. Ohne Kinderprofil gibt es hier nichts zu regeln, und darum auch nichts zu sehen. */
@Composable
internal fun GameSettings(room: GameRoom) {
    val graph = LocalContext.current.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
    if (family.children.isEmpty() || family.active.child) return
    val gate = rememberTvGate()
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
    var together by remember { mutableStateOf<Profile?>(null) }
    fun kid(id: String) = family.children.firstOrNull { it.id == id }
    Part("Spielen")
    // Was auf eine Antwort wartet, steht zuoberst.
    // Zählt noch ein Gerät für sich, wartet die Frage: Seine Zeit kennt hier niemand.
    if (family.link != null && lagging.isEmpty()) family.children.filter { it.id in book.ask }.forEach { kid -> TvEntry("zusammen/${kid.id}", "Spielzeit für ${kid.name}: ${choice(room.allotment(kid.id).limit)}", NOW_TOGETHER) { gate { together = kid } } }
    choices.forEach { c -> kid(c.kid)?.let { kid -> TvEntry("wahl/${kid.id}/${c.game}", openTitle(kid.name, c.cards.size), openText(c.game, c.cards.size)) { gate { choosing = kid to c.game } } } }
    family.children.forEach { kid -> TvEntry("spielzeit/${kid.id}", "Spielzeit für ${kid.name}", room.summary(kid.id)) { gate { open = kid } }; TvEntry("radio/${kid.id}", "Kinderradio für ${kid.name}", rules[kid.id].orDefault().summary(room.allotment(kid.id).limit > 0 && kid.id !in book.away)) { gate { tuning = kid } } }
    if (kept.isNotEmpty()) TvEntry("aufgehoben", KEPT, keptLine(kept.sumOf { it.cards.size })) { gate { keeping = true } }
    Text((listOf(rules(family.link != null), if (family.pin == null) NO_PIN else null, lagging(lagging).takeIf { family.link != null && it.isNotEmpty() }) + stuck.map { s -> kid(s.kid)?.let { s.text(it.name) } }).filterNotNull().joinToString(" "), Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = quiet)
    TvEntry("spielstimme", VOICE, VOICE_LINE) { gate { voice = true } }
    if (voice) VoiceDialog { voice = false }
    choosing?.let { (kid, game) -> ChoiceDialog(desk, kid, game) { choosing = null } }
    if (keeping) KeptDialog(desk, family.children) { keeping = false }
    together?.let { kid -> TogetherDialog(kid, room.allotment(kid.id).limit, { together = null }, { room.time.agree(kid.id) }) { open = kid } }
    tuning?.let { kid ->
        val rule = rules[kid.id].orDefault()
        TvDialog("radio", { tuning = null }) {
            Text("Kinderradio für ${kid.name}", Modifier.padding(start = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
            TvToggle("radio", "Kinderradio", RADIO_TEXT, rule.on) { on -> room.radio.rules.change(kid.id) { it.copy(on = on) } }
            if (rule.on) STATIONS.forEach { s -> TvToggle("sender/${s.id}", s.name, null, s.id !in rule.off) { on -> room.radio.rules.change(kid.id) { it.allow(s, on) } } }
            Text(radioRules(family.link != null, lagging), Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), style = MaterialTheme.typography.bodySmall, color = quiet)
        }
    }
    open?.let { kid ->
        val time = room.allotment(kid.id)
        TvDialog("regler", { open = null }) {
            Text("Spielzeit für ${kid.name}", Modifier.padding(start = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
            if (time.limit > 0) TvEntry("zugabe", TEN, TEN_TEXT, icon = R.drawable.ic_timer) { open = null; room.time.tenMore(kid.id) }
            TimeSlider(time.limit, { room.time.limit(kid.id, it) }) { open = null }
            // Für ein einzelnes Gerät sagt der Regler schon alles.
            val here = kid.id !in book.away
            if (time.limit > 0 && (family.link != null || !here)) TvToggle("hier", HERE, if (family.link != null) HERE_TEXT else null, here) { room.time.here(kid.id, it) }
        }
    }
}

/** Links weniger, rechts mehr, OK schliesst. Gespeichert wird beim Loslassen der Taste, damit gehaltene Tasten flüssig laufen. */
@Composable
private fun TimeSlider(limit: Int, onSet: (Int) -> Unit, onClose: () -> Unit) {
    var chosen by remember(limit) { mutableIntStateOf(limit) }
    val save by rememberUpdatedState { if (chosen != limit) onSet(chosen) }
    DisposableEffect(Unit) { onDispose { save() } }
    TvEntry("regler", "Jeden Tag: ${choice(chosen)}", if (chosen == 0) OFF_TEXT else if (chosen >= Allotment.ALL) LIMITLESS_TEXT else "Mit links und rechts einstellen", Modifier.onPreviewKeyEvent { e ->
        val up = when (e.key) { Key.DirectionRight -> true; Key.DirectionLeft -> false; else -> return@onPreviewKeyEvent false }
        if (e.type == KeyEventType.KeyDown) chosen = Allotment.next(chosen, up) else save()
        true
    }) { save(); onClose() }
    val full = MaterialTheme.colorScheme.primary
    Canvas(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp).fillMaxWidth().height(28.dp)) {
        val r = size.height / 2; val long = size.width - 2 * r; val x = r + long * Allotment.place(chosen) / Allotment.SPAN; val thick = 7.dp.toPx(); val tip = lerp(full, Color.White, .5f)
        // Ein Strich je zehn Minuten, längere an beiden Enden.
        fun mark(place: Float, h: Float) { val at = r + long * place / Allotment.SPAN; drawLine(Color.White.copy(alpha = if (at <= x) .6f else .38f), Offset(at, r - h / 2), Offset(at, r + h / 2), 1.5.dp.toPx(), StrokeCap.Round) }
        for (m in Allotment.STEP until Allotment.MOST + 1 step Allotment.STEP) mark(Allotment.place(m), 15.dp.toPx())
        mark(0f, 22.dp.toPx()); mark(Allotment.SPAN.toFloat(), 22.dp.toPx())
        inset(r, 0f, r, 0f) { rail(Allotment.place(chosen) / Allotment.SPAN, r - thick / 2, thick, full, tip, Color(0xFF59636F)) }
        drawCircle(full, r + 3.dp.toPx(), Offset(x, r), .22f); drawCircle(Color(0xFF59677A), r - 2.dp.toPx(), Offset(x, r)); drawCircle(tip, r - 6.dp.toPx(), Offset(x, r)); drawCircle(Color.White, r - 3.dp.toPx(), Offset(x, r), style = Stroke(2.dp.toPx()))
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
