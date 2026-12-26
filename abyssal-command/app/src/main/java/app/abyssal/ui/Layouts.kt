package app.abyssal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import app.abyssal.GameViewModel
import app.abyssal.HudState
import app.abyssal.Settings
import app.abyssal.fold.DeckLayout
import app.abyssal.game.GameState
import app.abyssal.game.Helm
import app.abyssal.game.Phase

/** Alles, was die drei Layouts gemeinsam brauchen. */
class DeckScope(
    val state: State<GameState>,
    val clock: State<Double>,
    val hud: HudState,
    val settings: Settings,
    val vm: GameViewModel,
    /** Abstände zu Kameraausschnitt und Displayrand. */
    val safe: PaddingValues,
    val layout: DeckLayout,
)

private val HingeFrameHeight = 28.dp

// --- a) Tabletop ---

/**
 * Sicht oberhalb, Kommandopult unterhalb der Falz. Die Falz teilt exakt an [hinge]; der
 * Metallrahmen deckt sie mittig ab und trägt keine Bedienelemente.
 */
@Composable
fun TabletopLayout(deck: DeckScope, hinge: IntRect) = with(LocalDensity.current) {
    val frameTop = (hinge.center.y.toDp() - HingeFrameHeight / 2).coerceAtMost(hinge.top.toDp())
    val frameBottom = (hinge.center.y.toDp() + HingeFrameHeight / 2).coerceAtLeast(hinge.bottom.toDp())

    Box(Modifier.fillMaxSize().background(Deck.Abyss)) {
        Box(Modifier.fillMaxWidth().height(hinge.top.toDp()).testTag("viewport")) {
            DeepSeaView(deck.state, deck.clock, Modifier.fillMaxSize())
            ViewportReadout(
                deck.hud,
                Modifier.padding(deck.safe.topAndSides()).padding(bottom = hinge.top.toDp() - frameTop),
                large = true,
            )
        }
        HingeFrame(Modifier.offset(y = frameTop).fillMaxWidth().height(frameBottom - frameTop).testTag("hinge"))
        Box(
            Modifier
                .padding(top = frameBottom)
                .fillMaxSize()
                .padding(deck.safe.bottomAndSides())
                .padding(12.dp)
                .testTag("console"),
        ) {
            if (deck.hud.phase == Phase.RUNNING) TabletopConsole(deck)
            else PhaseMenu(deck, wide = true, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun TabletopConsole(deck: DeckScope) {
    val hud = deck.hud
    val vm = deck.vm
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Gauge("Hülle", hud.hull, Modifier.weight(1f))
            Gauge("Batterie", hud.battery, Modifier.weight(1f))
            NoiseGauge(hud, Modifier.weight(1f))
            Readout("Fahrt", hud.speedText(), size = 16)
            Readout("Daten", "${hud.data}", color = Deck.Amber, size = 16)
        }
        Row(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) {
            EnergyPanel(hud.energy, hud.economy, vm, Modifier.weight(1.25f).fillMaxHeight())
            DivePad(vm, Modifier.weight(0.75f).fillMaxHeight())
            ThrottlePad(hud.throttlePercent, vm, Modifier.weight(0.75f).fillMaxHeight())
            Column(Modifier.weight(1.1f).fillMaxHeight(), Arrangement.spacedBy(10.dp)) {
                PingButton(hud, vm, Modifier.fillMaxWidth().weight(1.3f))
                ScanButton(hud, vm, Modifier.fillMaxWidth().weight(1.3f))
                Row(Modifier.weight(0.8f), Arrangement.spacedBy(10.dp)) {
                    PauseButton(vm, Modifier.weight(1f).fillMaxHeight())
                    MuteButton(deck.settings.muted, vm, Modifier.fillMaxHeight().width(64.dp))
                }
            }
        }
    }
}

/** Gebürstetes Metall mit Nieten über der physischen Falz. */
@Composable
private fun HingeFrame(modifier: Modifier) = Canvas(modifier) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF3A4F56), Color(0xFF1A282D), Color(0xFF0C1417), Color(0xFF1A282D), Color(0xFF3A4F56))))
    drawLine(Color(0xFF5E7A83), Offset(0f, 0f), Offset(size.width, 0f), 1.5f * density)
    drawLine(Color(0xFF5E7A83), Offset(0f, size.height), Offset(size.width, size.height), 1.5f * density)
    drawRect(Color.Black, Offset(0f, center.y - 1.5f * density), Size(size.width, 3f * density))
    val step = 64f * density
    var x = step / 2
    while (x < size.width) {
        for (y in listOf(size.height * 0.24f, size.height * 0.76f)) {
            drawCircle(Color(0xFF0A1215), 2.8f * density, Offset(x, y))
            drawCircle(Color(0xFF7D99A2), 1.7f * density, Offset(x - 0.4f * density, y - 0.4f * density))
        }
        x += step
    }
}

// --- b) Aufgeklappt ---

/** Grosse Sicht links oben, Steuerung darunter, Lagebild rechts. In Buchhaltung liegt die Spaltengrenze auf der Falz. */
@Composable
fun ExpandedLayout(deck: DeckScope, hinge: IntRect?) = with(LocalDensity.current) {
    val hud = deck.hud
    val vm = deck.vm
    BoxWithConstraints(Modifier.fillMaxSize().background(Deck.Abyss)) {
        val leftWidth = hinge?.left?.toDp() ?: (maxWidth * 0.63f)
        val gap = hinge?.width?.toDp() ?: 0.dp
        Row(Modifier.fillMaxSize().behindMenu(hud.phase)) {
            Column(Modifier.width(leftWidth).fillMaxHeight()) {
                Box(Modifier.weight(1f).fillMaxWidth().testTag("viewport")) {
                    DeepSeaView(deck.state, deck.clock, Modifier.fillMaxSize())
                    ViewportReadout(hud, Modifier.padding(deck.safe.topAndStart()), large = true)
                }
                Column(
                    Modifier.padding(deck.safe.bottomAndStart()).padding(12.dp).testTag("console"),
                    Arrangement.spacedBy(10.dp),
                ) {
                    Row(Modifier.height(188.dp), Arrangement.spacedBy(10.dp)) {
                        DivePad(vm, Modifier.weight(0.8f).fillMaxHeight())
                        ThrottlePad(hud.throttlePercent, vm, Modifier.weight(0.8f).fillMaxHeight())
                        Column(Modifier.weight(1.3f).fillMaxHeight(), Arrangement.spacedBy(8.dp)) {
                            PingButton(hud, vm, Modifier.fillMaxWidth().weight(1f))
                            ScanButton(hud, vm, Modifier.fillMaxWidth().weight(1f))
                        }
                    }
                    EnergyPanel(hud.energy, hud.economy, vm, Modifier.fillMaxWidth(), compact = true)
                }
            }
            Column(
                Modifier.padding(start = gap).weight(1f).fillMaxHeight().padding(deck.safe.endAndVertical()).padding(12.dp),
                Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PauseButton(vm, Modifier.weight(1f))
                    MuteButton(deck.settings.muted, vm)
                }
                Panel(null, Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Gauge("Hülle", hud.hull)
                        Gauge("Batterie", hud.battery)
                        NoiseGauge(hud)
                    }
                }
                Panel("Sektorkarte", Modifier.fillMaxWidth(), trailing = "${hud.distance}/1000 m") {
                    SectorMap(deck.state, Modifier.fillMaxWidth().height(130.dp))
                }
                LogPanel(hud.log, Modifier.fillMaxWidth().weight(1f))
                UpgradePanel(hud.data, hud.upgrades, vm, Modifier.fillMaxWidth())
            }
        }
        // In Buchhaltung liegt das Menü ganz auf der rechten Hälfte statt quer über der Falz.
        MenuOverlay(deck, hinge?.right?.toDp() ?: 0.dp)
    }
}

// --- c) Aussendisplay ---

/** «Brücken-Check-in»: Werte oben, Entscheidungen unten in Daumenreichweite. */
@Composable
fun CoverLayout(deck: DeckScope) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Deck.Abyss)) {
        val short = maxHeight < 480.dp
        val sideways = short && maxWidth >= 600.dp
        val viewHeight = (maxHeight * 0.24f).coerceAtLeast(110.dp)
        val background = Modifier.fillMaxSize().behindMenu(deck.hud.phase)
        if (sideways) {
            Row(background.padding(deck.safe).padding(12.dp), Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                    CoverHeader(deck)
                    CoverView(deck, 130.dp)
                    CoverGauges(deck.hud)
                }
                Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) {
                    LogPanel(deck.hud.log, Modifier.fillMaxWidth().weight(1f))
                    Decisions(deck)
                }
            }
        } else if (short) {
            // Kleines geteiltes Fenster: Entscheidungen bleiben unten stehen, der Rest scrollt.
            Column(background.padding(deck.safe).padding(12.dp), Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                    CoverHeader(deck)
                    CoverGauges(deck.hud)
                    LogPanel(deck.hud.log, Modifier.fillMaxWidth().height(140.dp))
                }
                Decisions(deck)
            }
        } else {
            Column(background.padding(deck.safe).padding(12.dp), Arrangement.spacedBy(10.dp)) {
                CoverHeader(deck)
                CoverView(deck, viewHeight)
                CoverGauges(deck.hud)
                LogPanel(deck.hud.log, Modifier.fillMaxWidth().weight(1f))
                Decisions(deck)
            }
        }
        MenuOverlay(deck)
    }
}

@Composable
private fun CoverHeader(deck: DeckScope) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Brücken-Check-in", style = Deck.Label.copy(fontWeight = FontWeight.Bold, fontSize = Deck.mono(17).fontSize), color = Deck.Text, maxLines = 1)
            Text(
                if (deck.hud.helm == Helm.HOLD) "Boot hält Position" else "Autopilot, ${deck.hud.speedText()}",
                style = Deck.Label, color = Deck.Teal, maxLines = 1,
            )
        }
        MuteButton(deck.settings.muted, deck.vm)
        GlyphButton(Glyph.PAUSE, "Pause", { deck.vm.setPaused(true) })
    }
}

@Composable
private fun CoverView(deck: DeckScope, height: Dp) = Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(12.dp)).testTag("viewport")) {
    DeepSeaView(deck.state, deck.clock, Modifier.fillMaxSize())
}

@Composable
private fun CoverGauges(hud: HudState) = Panel(null, Modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(16.dp)) {
        Gauge("Hülle", hud.hull, Modifier.weight(1f))
        Gauge("Batterie", hud.battery, Modifier.weight(1f))
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Readout("Tiefe", "${hud.depth} m", color = Deck.Teal)
        Readout("Station", "${1000 - hud.distance.coerceAtMost(1000)} m")
        Readout("Daten", "${hud.data}", color = Deck.Amber)
    }
}

@Composable
private fun Decisions(deck: DeckScope) {
    val hud = deck.hud
    val vm = deck.vm
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 124.dp).testTag("console"), Arrangement.spacedBy(8.dp)) {
        val each = Modifier.weight(1f).fillMaxHeight()
        DeckButton(
            "Drohne aussenden", vm::launchDrone, each, Glyph.DRONE, stacked = true, enabled = hud.droneReady,
            note = when {
                hud.droneSeconds != null -> "zurück ${hud.droneSeconds} s"
                hud.droneCooldown > 0 -> "in ${hud.droneCooldown} s"
                !hud.droneReady -> "Akku tief"
                else -> "−6 %"
            },
        )
        DeckButton(
            "Not-Reparatur", vm::emergencyRepair, each, Glyph.REPAIR, stacked = true, enabled = hud.repairReady,
            note = when {
                hud.repairCooldown > 0 -> "in ${hud.repairCooldown} s"
                hud.hull >= 100 -> "Hülle intakt"
                !hud.repairReady -> "Akku tief"
                else -> "−12 %"
            },
        )
        DeckButton(
            "Energie sparen", vm::toggleEconomy, each, Glyph.ECONOMY, stacked = true, accent = Deck.Amber,
            active = hud.economy, note = if (hud.economy) "aktiv" else "aus",
        )
    }
}

// --- Gemeinsames ---

/** Solange ein Menü offen ist, erreichen Bedienungshilfen und Tastatur die Instrumente dahinter nicht. */
private fun Modifier.behindMenu(phase: Phase) = if (phase == Phase.RUNNING) this else
    clearAndSetSemantics {}.focusProperties { onEnter = { cancelFocusChange() } }.focusGroup()

/** Menü über dem abgedunkelten Spiel (Aufgeklappt und Aussendisplay). */
@Composable
private fun MenuOverlay(deck: DeckScope, start: Dp = 0.dp) {
    if (deck.hud.phase == Phase.RUNNING) return
    Box(
        Modifier.fillMaxSize().background(Deck.Abyss.copy(alpha = 0.72f)).blockTouches().padding(start = start).padding(deck.safe).padding(16.dp),
        contentAlignment = Alignment.Center,
    ) { PhaseMenu(deck, wide = false, Modifier.widthIn(max = 480.dp).fillMaxWidth()) }
}
