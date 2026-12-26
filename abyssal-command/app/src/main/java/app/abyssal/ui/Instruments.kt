package app.abyssal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.abyssal.GameViewModel
import app.abyssal.HudState
import app.abyssal.game.EnergyAllocation
import app.abyssal.game.EnergySystem
import app.abyssal.game.LogEntry
import app.abyssal.game.Phase
import app.abyssal.game.UpgradeType
import app.abyssal.game.Upgrades
import kotlin.math.abs
import kotlin.math.roundToInt

private val PanelShape = RoundedCornerShape(12.dp)
private val ButtonShape = RoundedCornerShape(10.dp)
/** Abstand der Endlagen vom Rand der Steuerfläche. */
private val PadInset = 40.dp

@Composable
fun Panel(title: String?, modifier: Modifier = Modifier, trailing: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .clip(PanelShape)
            .background(Deck.Panel)
            .border(1.dp, Deck.Line, PanelShape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (title != null) Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.SpaceBetween) {
            Text(title, style = Deck.Label, color = Deck.Muted, maxLines = 1)
            if (trailing != null) Text(trailing, style = Deck.mono(12), color = Deck.Amber, maxLines = 1)
        }
        content()
    }
}

// --- Symbole (prozedural gezeichnet) ---

enum class Glyph { PING, SCAN, PAUSE, DRONE, REPAIR, ECONOMY, SOUND, MUTE, PLUS, MINUS }

@Composable
fun GlyphIcon(glyph: Glyph, color: Color, size: Dp, modifier: Modifier = Modifier) =
    Canvas(modifier.size(size)) { drawGlyph(glyph, color) }

private fun DrawScope.drawGlyph(glyph: Glyph, color: Color) {
    val u = size.minDimension / 24f
    val stroke = Stroke(2f * u, cap = StrokeCap.Round)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), 2f * u, StrokeCap.Round)
    fun arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float) =
        drawArc(color, start, sweep, false, Offset((cx - r) * u, (cy - r) * u), Size(2 * r * u, 2 * r * u), style = stroke)
    fun poly(vararg p: Float) = Path().apply {
        moveTo(p[0] * u, p[1] * u)
        for (i in 2 until p.size step 2) lineTo(p[i] * u, p[i + 1] * u)
        close()
    }
    when (glyph) {
        Glyph.PING -> { drawCircle(color, 2.2f * u, Offset(6 * u, 12 * u)); for (r in listOf(6f, 10.5f, 15f)) arc(6f, 12f, r, -42f, 84f) }
        Glyph.SCAN -> { drawPath(poly(4f, 12f, 20f, 4f, 20f, 20f), color, style = stroke); line(9f, 12f, 16f, 12f) }
        Glyph.PAUSE -> { line(8f, 6f, 8f, 18f); line(16f, 6f, 16f, 18f) }
        Glyph.DRONE -> {
            line(5f, 7f, 19f, 17f); line(19f, 7f, 5f, 17f); drawCircle(color, 3f * u, Offset(12 * u, 12 * u))
            for ((x, y) in listOf(5f to 7f, 19f to 7f, 5f to 17f, 19f to 17f)) arc(x, y, 2.6f, 0f, 360f)
        }
        Glyph.REPAIR -> { arc(16.5f, 7.5f, 4f, 0f, 270f); line(13.5f, 10.5f, 5f, 19f) }
        Glyph.ECONOMY -> { drawRoundRect(color, Offset(3 * u, 7 * u), Size(16 * u, 10 * u), CornerRadius(2 * u), stroke); line(21.5f, 10.5f, 21.5f, 13.5f); line(6.5f, 10.5f, 6.5f, 13.5f) }
        Glyph.SOUND, Glyph.MUTE -> {
            drawPath(poly(4f, 9.5f, 7.5f, 9.5f, 12f, 5.5f, 12f, 18.5f, 7.5f, 14.5f, 4f, 14.5f), color)
            if (glyph == Glyph.SOUND) { arc(12f, 12f, 4f, -45f, 90f); arc(12f, 12f, 8f, -45f, 90f) } else { line(15.5f, 9.5f, 20.5f, 14.5f); line(20.5f, 9.5f, 15.5f, 14.5f) }
        }
        Glyph.PLUS -> { line(6f, 12f, 18f, 12f); line(12f, 6f, 12f, 18f) }
        Glyph.MINUS -> line(6f, 12f, 18f, 12f)
    }
}

// --- Knöpfe ---

/** Grosser Instrumentenknopf. [active] füllt ihn, z. B. während der Scan läuft. */
@Composable
fun DeckButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glyph: Glyph? = null,
    note: String? = null,
    accent: Color = Deck.Teal,
    enabled: Boolean = true,
    active: Boolean = false,
    stacked: Boolean = false,
) {
    val tint = if (active) Deck.Abyss else if (enabled) accent else Deck.Muted.copy(alpha = 0.7f)
    val base = modifier
        .heightIn(min = 48.dp)
        .clip(ButtonShape)
        .background(if (active) accent else Deck.PanelHigh)
        .border(1.5.dp, if (enabled) accent.copy(alpha = 0.7f) else Deck.Line, ButtonShape)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 6.dp)
    val texts: @Composable (TextAlign) -> Unit = { align ->
        Text(label, style = Deck.Label.copy(fontSize = Deck.mono(14).fontSize, fontWeight = FontWeight.SemiBold), color = tint, textAlign = align, maxLines = if (stacked) 3 else 2, overflow = TextOverflow.Ellipsis)
        if (note != null) Text(note, style = Deck.mono(12), color = if (active) Deck.Abyss else Deck.Muted, textAlign = align, maxLines = 2)
    }
    if (stacked) {
        Column(base, Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            if (glyph != null) GlyphIcon(glyph, tint, 28.dp)
            texts(TextAlign.Center)
        }
    } else {
        Row(base, Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            if (glyph != null) GlyphIcon(glyph, tint, 24.dp)
            Column { texts(TextAlign.Start) }
        }
    }
}

@Composable
fun GlyphButton(glyph: Glyph, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Deck.Text, enabled: Boolean = true) {
    Box(
        modifier
            .size(48.dp)
            .clip(ButtonShape)
            .background(Deck.PanelHigh)
            .border(1.dp, Deck.Line, ButtonShape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { GlyphIcon(glyph, if (enabled) tint else Deck.Line, 22.dp) }
}

@Composable
fun PingButton(hud: HudState, vm: GameViewModel, modifier: Modifier = Modifier) =
    DeckButton("Aktiv-Ping", vm::ping, modifier, Glyph.PING, note = "−3 % Batterie", enabled = hud.pingReady)

@Composable
fun ScanButton(hud: HudState, vm: GameViewModel, modifier: Modifier = Modifier) =
    DeckButton(
        "Scan-Strahl", vm::toggleScan, modifier, Glyph.SCAN, accent = Deck.Amber, enabled = hud.canScan, active = hud.scanning,
        note = if (hud.scanning) "erfasst Daten" else if (hud.canScan) "Ziel in Reichweite" else "kein Ziel",
    )

@Composable
fun PauseButton(vm: GameViewModel, modifier: Modifier = Modifier) =
    DeckButton("Pause", { vm.setPaused(true) }, modifier, Glyph.PAUSE, accent = Deck.Text)

@Composable
fun MuteButton(muted: Boolean, vm: GameViewModel, modifier: Modifier = Modifier) = GlyphButton(
    if (muted) Glyph.MUTE else Glyph.SOUND,
    if (muted) "Ton einschalten" else "Ton ausschalten",
    { vm.changeSettings { it.copy(muted = !it.muted) } },
    modifier,
    tint = if (muted) Deck.Muted else Deck.Teal,
)

// --- Energie ---

private fun EnergySystem.label() = when (this) {
    EnergySystem.DRIVE -> "Antrieb"
    EnergySystem.SONAR -> "Sonar"
    EnergySystem.HULL -> "Hülle"
}

@Composable
fun EnergyPanel(energy: EnergyAllocation, economy: Boolean, vm: GameViewModel, modifier: Modifier = Modifier, compact: Boolean = false) {
    Panel("Energie", modifier, trailing = "frei ${energy.free}/${EnergyAllocation.BUDGET}") {
        if (compact) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (system in EnergySystem.entries) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(system.label(), style = Deck.Label, color = Deck.Text)
                    Segments(energy[system], Modifier.fillMaxWidth().padding(vertical = 6.dp).height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Stepper(system, energy, vm) }
                }
            }
            EconomyButton(economy, vm, Modifier.padding(top = 8.dp))
        } else {
            Column(Modifier.weight(1f), Arrangement.SpaceEvenly) {
                for (system in EnergySystem.entries) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text(system.label(), style = Deck.Label, color = Deck.Text)
                            Text("${energy[system]}", style = Deck.mono(14, FontWeight.Bold), color = Deck.Amber)
                        }
                        Segments(energy[system], Modifier.fillMaxWidth().padding(top = 6.dp).height(12.dp))
                    }
                    Stepper(system, energy, vm)
                }
            }
            EconomyButton(economy, vm)
        }
    }
}

@Composable
private fun EconomyButton(active: Boolean, vm: GameViewModel, modifier: Modifier = Modifier) = DeckButton(
    if (active) "Sparmodus aktiv" else "Sparmodus", vm::toggleEconomy, modifier.fillMaxWidth(), Glyph.ECONOMY,
    accent = Deck.Amber, active = active,
)

@Composable
private fun Stepper(system: EnergySystem, energy: EnergyAllocation, vm: GameViewModel) {
    val value = energy[system]
    GlyphButton(Glyph.MINUS, "${system.label()} weniger Energie", { vm.setEnergy(system, value - 1) }, enabled = value > 0)
    GlyphButton(
        Glyph.PLUS, "${system.label()} mehr Energie", { vm.setEnergy(system, value + 1) },
        tint = Deck.Amber, enabled = value < EnergyAllocation.MAX_PER_SYSTEM && energy.free > 0,
    )
}

@Composable
private fun Segments(value: Int, modifier: Modifier) = Canvas(modifier) {
    val gap = 3f * density
    val w = (size.width - gap * (EnergyAllocation.MAX_PER_SYSTEM - 1)) / EnergyAllocation.MAX_PER_SYSTEM
    repeat(EnergyAllocation.MAX_PER_SYSTEM) { i ->
        drawRoundRect(if (i < value) Deck.Amber else Deck.Line, Offset(i * (w + gap), 0f), Size(w, size.height), CornerRadius(2f * density))
    }
}

// --- Steuerflächen ---

/** Tiefensteuerung: Abstand zur Mitte bestimmt die Sinkrate, Loslassen stellt auf null. */
@Composable
fun DivePad(vm: GameViewModel, modifier: Modifier = Modifier) {
    var knob by remember { mutableFloatStateOf(0f) }
    TouchPad(
        title = "Tiefe",
        top = "Hoch",
        bottom = "Runter",
        modifier = modifier.clearAndSetSemantics {
            contentDescription = "Tiefensteuerung"
            stateDescription = if (knob == 0f) "neutral" else "${if (knob < 0) "steigt" else "sinkt"} ${(abs(knob) * 100).roundToInt()} Prozent"
            progressBarRangeInfo = ProgressBarRangeInfo(knob, -1f..1f)
            setProgress { knob = it.coerceIn(-1f, 1f); vm.setDive(knob); true }
        },
        onPress = vm::click,
        onMove = { f ->
            val raw = f * 2f - 1f
            // Kleine Totzone um die Mitte, volle Rate schon vor dem Rand.
            knob = if (abs(raw) < 0.08f) 0f else (raw * 1.25f).coerceIn(-1f, 1f)
            vm.setDive(knob)
        },
        onRelease = { knob = 0f; vm.setDive(0f) },
    ) { inset ->
        val travel = (size.height - inset * 2) / 2
        val y = center.y + knob * travel * 0.8f
        drawLine(Deck.Line, Offset(size.width * 0.2f, center.y), Offset(size.width * 0.8f, center.y), 2f * density)
        if (knob != 0f) drawLine(Deck.Teal, Offset(center.x, center.y), Offset(center.x, y), 4f * density, StrokeCap.Round)
        drawKnob(y, if (knob != 0f) Deck.Teal else Deck.Muted)
    }
}

/** Schubhebel: bleibt stehen, wo er losgelassen wird. */
@Composable
fun ThrottlePad(percent: Int, vm: GameViewModel, modifier: Modifier = Modifier) {
    val current by rememberUpdatedState(percent)
    fun set(value: Float) {
        // Rasten in 10-%-Schritten; jede Raste klickt spürbar.
        val step = (value * 10).roundToInt().coerceIn(0, 10)
        if (step * 10 != current) { vm.setThrottle(step / 10f); vm.click() }
    }
    TouchPad(
        title = "Schub $percent %",
        top = "Voll",
        bottom = "Stopp",
        modifier = modifier.clearAndSetSemantics {
            contentDescription = "Schub"
            stateDescription = "$percent Prozent"
            progressBarRangeInfo = ProgressBarRangeInfo(percent / 100f, 0f..1f, 9)
            setProgress { set(it); true }
        },
        onMove = { f -> set(1f - f) },
    ) { inset ->
        val travel = size.height - inset * 2
        val y = size.height - inset - travel * percent / 100f
        for (i in 0..4) {
            val ty = inset + travel * i / 4
            drawLine(Deck.Line, Offset(size.width * 0.25f, ty), Offset(size.width * 0.75f, ty), 2f * density)
        }
        drawLine(Deck.Amber, Offset(center.x, size.height - inset), Offset(center.x, y), 6f * density, StrokeCap.Round)
        drawKnob(y, Deck.Amber)
    }
}

private fun DrawScope.drawKnob(y: Float, color: Color) {
    val w = size.width * 0.62f
    val h = 26f * density
    drawRoundRect(Deck.PanelHigh, Offset(center.x - w / 2, y - h / 2), Size(w, h), CornerRadius(7f * density))
    drawRoundRect(color, Offset(center.x - w / 2, y - h / 2), Size(w, h), CornerRadius(7f * density), Stroke(2f * density))
    drawLine(color, Offset(center.x - w * 0.25f, y), Offset(center.x + w * 0.25f, y), 2.5f * density, StrokeCap.Round)
}

@Composable
private fun TouchPad(
    title: String,
    top: String,
    bottom: String,
    modifier: Modifier,
    onMove: (Float) -> Unit,
    onPress: () -> Unit = {},
    onRelease: () -> Unit = {},
    draw: DrawScope.(inset: Float) -> Unit,
) {
    val move by rememberUpdatedState(onMove)
    val press by rememberUpdatedState(onPress)
    val release by rememberUpdatedState(onRelease)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = Deck.Label, color = Deck.Muted, maxLines = 1, modifier = Modifier.padding(bottom = 6.dp))
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(PanelShape)
                .background(Deck.Abyss)
                .border(1.5.dp, Deck.Line, PanelShape)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        press()
                        // finally: auch wenn das Layout beim Falten mitten in der Geste verschwindet.
                        try {
                            val inset = PadInset.toPx()
                            var change = down
                            while (true) {
                                // Gleiche Geometrie wie beim Zeichnen: Der Griff liegt unter dem Finger.
                                move(((change.position.y - inset) / (size.height - 2 * inset)).coerceIn(0f, 1f))
                                change.consume()
                                val pressed = awaitPointerEvent().changes.filter { it.pressed }
                                // Beim Umgreifen übernimmt der zweite Finger nahtlos.
                                change = pressed.firstOrNull { it.id == change.id } ?: pressed.firstOrNull() ?: break
                            }
                        } finally {
                            release()
                        }
                    }
                }
                .drawBehind { draw(PadInset.toPx()) },
        ) {
            Text(top, style = Deck.Label, color = Deck.Muted, modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp))
            Text(bottom, style = Deck.Label, color = Deck.Muted, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp))
        }
    }
}

// --- Anzeigen ---

@Composable
fun Gauge(label: String, percent: Int, modifier: Modifier = Modifier, color: Color = Deck.gauge(percent), marker: Float? = null) {
    Column(modifier.clearAndSetSemantics { contentDescription = "$label $percent Prozent" }) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
            Text(label, style = Deck.Label, color = Deck.Muted, maxLines = 1)
            Text("$percent %", style = Deck.mono(14, FontWeight.Bold), color = color, maxLines = 1)
        }
        Canvas(Modifier.fillMaxWidth().padding(top = 3.dp).height(6.dp)) {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(Deck.Line, cornerRadius = r)
            drawRoundRect(color, size = Size(size.width * percent / 100f, size.height), cornerRadius = r)
            if (marker != null) drawLine(Deck.Text, Offset(size.width * marker, -2f * density), Offset(size.width * marker, size.height + 2f * density), 2f * density)
        }
    }
}

@Composable
fun NoiseGauge(hud: HudState, modifier: Modifier = Modifier) = Gauge(
    if (hud.threatPercent >= 60) "Lärm – Verfolger!" else "Lärm", hud.noisePercent, modifier,
    color = if (hud.noiseCritical || hud.threatPercent >= 60) Deck.Red else Deck.Teal, marker = 0.5f,
)

@Composable
fun Readout(label: String, value: String, modifier: Modifier = Modifier, color: Color = Deck.Text, size: Int = 20) {
    Column(modifier) {
        Text(label, style = Deck.Label, color = Deck.Muted, maxLines = 1)
        Text(value, style = Deck.mono(size, FontWeight.Bold), color = color, maxLines = 1)
    }
}

@Composable
fun LogPanel(log: List<LogEntry>, modifier: Modifier = Modifier) {
    val list = rememberLazyListState()
    LaunchedEffect(log.firstOrNull()?.id) { list.scrollToItem(0) }
    Panel("Logbuch", modifier) {
        LazyColumn(Modifier.fillMaxSize(), list, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            items(log, key = { it.id }) { entry ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("%d:%02d".format(entry.time / 60, entry.time % 60), style = Deck.mono(12), color = Deck.Muted)
                    Text(entry.text, style = Deck.Label.copy(fontWeight = FontWeight.Normal), color = Deck.level(entry.level))
                }
            }
        }
    }
}

@Composable
fun UpgradePanel(data: Int, upgrades: Upgrades, vm: GameViewModel, modifier: Modifier = Modifier) {
    Panel("Ausbau", modifier, trailing = "$data Daten") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (type in UpgradeType.entries) {
                val cost = upgrades.cost(type)
                val (name, effect) = when (type) {
                    UpgradeType.BATTERY -> "Stärkere Batterie" to "weniger Verbrauch"
                    UpgradeType.DRIVE -> "Leiserer Antrieb" to "weniger Lärm"
                    UpgradeType.HULL -> "Robustere Hülle" to "weniger Schaden"
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(name, style = Deck.Label, color = Deck.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Stufe ${upgrades[type]}/${Upgrades.MAX_LEVEL}, $effect", style = Deck.Label.copy(fontWeight = FontWeight.Normal, letterSpacing = Deck.mono(1).letterSpacing), color = Deck.Muted, maxLines = 2)
                    }
                    Spacer(Modifier.width(8.dp))
                    DeckButton(
                        if (cost == null) "Max" else "$cost", { vm.buyUpgrade(type) }, Modifier.width(72.dp),
                        accent = Deck.Teal, enabled = cost != null && data >= cost,
                    )
                }
            }
        }
    }
}

/** Anzeigen über der Tiefsee-Ansicht: nur Werte, keine Bedienelemente. */
@Composable
fun ViewportReadout(hud: HudState, modifier: Modifier = Modifier, large: Boolean = false) {
    val size = if (large) 34 else 24
    Box(modifier.fillMaxSize().padding(16.dp)) {
        Readout("Tiefe", "${hud.depth} m", Modifier.align(Alignment.TopStart), Deck.Teal, size)
        Column(Modifier.align(Alignment.TopEnd), horizontalAlignment = Alignment.End) {
            Text("Sektor ${hud.sector} · Station", style = Deck.Label, color = Deck.Muted)
            Text("${1000 - hud.distance.coerceAtMost(1000)} m", style = Deck.mono(size, FontWeight.Bold), color = Deck.Amber)
        }
        val alert = when {
            hud.phase != Phase.RUNNING -> null
            hud.hull < 30 -> "HÜLLE KRITISCH"
            hud.battery < 25 -> "BATTERIE SCHWACH"
            hud.threatPercent >= 60 -> "GROSSER KONTAKT – LEISER FAHREN"
            else -> null
        }
        if (alert != null) Text(
            alert, style = Deck.mono(14, FontWeight.Bold), color = Deck.Red,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).background(Deck.Abyss.copy(alpha = 0.75f), ButtonShape).padding(horizontal = 12.dp, vertical = 6.dp),
        )
        Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp)) {
            drawRoundRect(Deck.Line, cornerRadius = CornerRadius(2f * density))
            drawRoundRect(Deck.Amber, size = Size(this.size.width * hud.distance / 1000f, this.size.height), cornerRadius = CornerRadius(2f * density))
        }
    }
}

fun HudState.speedText() = "${speedTenths / 10},${speedTenths % 10} m/s"
