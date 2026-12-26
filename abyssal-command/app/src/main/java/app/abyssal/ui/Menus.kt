package app.abyssal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.abyssal.GameViewModel
import app.abyssal.HudState
import app.abyssal.SectorReport
import app.abyssal.Settings
import app.abyssal.fold.LayoutOverride
import app.abyssal.game.FailReason
import app.abyssal.game.Phase

private val Body = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, color = Deck.Text)

/** Menü für alle Phasen ausser dem laufenden Spiel. [wide] ordnet den Inhalt in zwei Spalten an. */
@Composable
fun PhaseMenu(deck: DeckScope, wide: Boolean, modifier: Modifier = Modifier) {
    val hud = deck.hud
    val settings = deck.settings
    val vm = deck.vm
    // Tastatur und Gamepad beginnen im Menü, nicht auf den Instrumenten dahinter.
    val focus = remember { FocusRequester() }
    LaunchedEffect(hud.phase) { focus.requestFocus() }
    Column(
        modifier
            .focusRequester(focus)
            .focusGroup()
            .clip(RoundedCornerShape(16.dp))
            .background(Deck.Panel)
            .border(1.dp, Deck.Line, RoundedCornerShape(16.dp))
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when (hud.phase) {
            Phase.BRIEFING -> Briefing(settings, vm, wide)
            Phase.PAUSED -> PauseMenu(deck, wide)
            Phase.SECTOR_CLEARED -> Result(hud, vm, wide)
            Phase.FAILED -> Result(hud, vm, wide)
            Phase.RUNNING -> Unit
        }
    }
}

@Composable
private fun Title(text: String, color: Color = Deck.Teal) =
    Text(text, style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold), color = color, modifier = Modifier.semantics { heading() })

/** Zwei Spalten im breiten Kommandopult, sonst untereinander. */
@Composable
private fun Split(wide: Boolean, first: @Composable () -> Unit, second: @Composable () -> Unit) {
    if (wide) {
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) { first() }
            Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) { second() }
        }
    } else {
        first()
        second()
    }
}

@Composable
private fun Briefing(settings: Settings, vm: GameViewModel, wide: Boolean) = Split(
    wide,
    first = {
        Title("Abyssal Command")
        Text("Bringe das Forschungsboot durch die Schlucht zur nächsten Station: 1000 m Fahrt, Start in 500 m Tiefe.", style = Body)
        Text("Der Aktiv-Ping macht Felsen, Druckzonen und verborgene Anomalien sichtbar. Der Scan-Strahl holt daraus Forschungsdaten für den Ausbau.", style = Body)
        Text("Beides kostet Batterie, und Lärm lockt an, was hier unten lebt.", style = Body)
    },
    second = {
        DeckButton("Einsatz starten", vm::start, Modifier.fillMaxWidth().heightIn(min = 64.dp), accent = Deck.Amber, active = true)
        CommonSettings(settings, vm)
    },
)

@Composable
private fun PauseMenu(deck: DeckScope, wide: Boolean) = with(deck) { Split(
    wide,
    first = {
        Title("Pause")
        Text("Sektor ${hud.sector}, noch ${1000 - hud.distance} m bis zur Station. Tiefe ${hud.depth} m.", style = Body)
        DeckButton("Weiter", { vm.setPaused(false) }, Modifier.fillMaxWidth().heightIn(min = 64.dp), accent = Deck.Teal, active = true)
        DeckButton("Einsatz neu beginnen", vm::newGame, Modifier.fillMaxWidth(), accent = Deck.Red)
    },
    second = {
        CommonSettings(settings, vm)
        Choice("Layout (Test), aktiv: ${layout.label}", LayoutOverride.entries, settings.layoutOverride, { it.label }) { choice ->
            vm.changeSettings { it.copy(layoutOverride = choice) }
        }
    },
) }

@Composable
private fun CommonSettings(settings: Settings, vm: GameViewModel) {
    Choice("Ton", listOf(false, true), settings.muted, { if (it) "Aus" else "Ein" }) { muted -> vm.changeSettings { it.copy(muted = muted) } }
    Choice("Vibration", listOf(true, false), settings.haptics, { if (it) "Ein" else "Aus" }) { on -> vm.changeSettings { it.copy(haptics = on) } }
    Choice("Zugeklappt", listOf(true, false), settings.coverAutopilot, { if (it) "Autopilot fährt" else "Boot hält an" }) { on ->
        vm.changeSettings { it.copy(coverAutopilot = on) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(label: String, options: List<T>, selected: T, name: (T) -> String, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = Deck.Label, color = Deck.Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in options) {
                val on = option == selected
                Text(
                    name(option),
                    style = Deck.Label.copy(fontSize = 14.sp),
                    color = if (on) Deck.Abyss else Deck.Text,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (on) Deck.Teal else Deck.PanelHigh)
                        .selectable(on, role = Role.RadioButton) { if (!on) onSelect(option) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
        }
    }
}

@Composable
private fun Result(hud: HudState, vm: GameViewModel, wide: Boolean) {
    val cleared = hud.phase == Phase.SECTOR_CLEARED
    val report = hud.report ?: return
    Split(
        wide,
        first = {
            Title(if (cleared) "Sektor ${hud.sector} geschafft" else "Mission abgebrochen", if (cleared) Deck.Teal else Deck.Red)
            Text(
                when {
                    cleared -> "Die Station lädt die Batterie und flickt die Hülle. Der nächste Sektor ist tiefer und enger."
                    hud.failReason == FailReason.HULL -> "Die Hülle hat bei ${hud.distance} m in Sektor ${hud.sector} nachgegeben."
                    else -> "Die Batterie war bei ${hud.distance} m in Sektor ${hud.sector} leer."
                },
                style = Body,
            )
            ReportTable(hud, report)
            if (!cleared) NewGameButton(vm)
        },
        second = {
            if (cleared) {
                UpgradePanel(hud.data, hud.upgrades, vm)
                DeckButton("Weiter in Sektor ${hud.sector + 1}", vm::nextSector, Modifier.fillMaxWidth().heightIn(min = 64.dp), accent = Deck.Amber, active = true)
            }
        },
    )
}

@Composable
private fun NewGameButton(vm: GameViewModel) =
    DeckButton("Neuer Einsatz", vm::newGame, Modifier.fillMaxWidth().heightIn(min = 64.dp), accent = Deck.Amber, active = true)

@Composable
private fun ReportTable(hud: HudState, report: SectorReport) {
    val seconds = report.stats.seconds.toInt()
    val rows = buildList {
        if (hud.phase == Phase.SECTOR_CLEARED) add("Wertung" to report.grade)
        add("Zeit" to "%d:%02d".format(seconds / 60, seconds % 60))
        add("Hülle" to "${hud.hull} %")
        add("Batterie" to "${hud.battery} %")
        add("Anomalien erfasst" to "${report.anomaliesDone}/${report.anomaliesTotal}")
        add("Daten in diesem Sektor" to "${report.stats.data.toInt()}")
        add("Kollisionen" to "${report.stats.collisions}")
        add("Daten insgesamt" to "${hud.totalData}")
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((label, value) in rows) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(label, style = Body.copy(fontSize = 14.sp), color = Deck.Muted)
            Text(value, style = Deck.mono(15, FontWeight.Bold), color = if (label == "Wertung") Deck.Amber else Deck.Text)
        }
    }
}
