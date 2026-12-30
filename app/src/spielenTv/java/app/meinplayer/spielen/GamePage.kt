package app.meinplayer.spielen

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import app.meinplayer.tv.EdgeX
import app.meinplayer.tv.EdgeY
import app.meinplayer.tv.Entry
import app.meinplayer.tv.FocusArea
import app.meinplayer.tv.Group
import app.meinplayer.tv.Part
import app.meinplayer.tv.RailWidth
import app.meinplayer.tv.TvAction
import app.meinplayer.tv.TvCard
import app.meinplayer.tv.TvEntry
import app.meinplayer.tv.TvMenu
import app.meinplayer.tv.quiet
import app.meinplayer.tv.rememberTvGate

/** Je Spiel eine grosse Karte nebeneinander. Ein Druck auf OK genügt. */
@Composable
internal fun GamePage(room: GameRoom) {
    val context = LocalContext.current
    val time = room.allotment(context.graph.user.active.id)
    val group = remember { Group() }.apply { entry = "spiel/${room.games.first().id}" }
    Entry(group.entry)
    // Zwei Karten sollen ganz zu sehen sein, damit niemand das zweite Spiel suchen muss.
    val wide = if (room.games.size == 1) 560.dp else 376.dp
    Column(Modifier.fillMaxSize().padding(top = EdgeY, bottom = EdgeY), Arrangement.Center) {
        FocusArea(group) { area ->
            // Ein einzelnes Spiel steht in der Mitte, mehrere ziehen wie jede Reihe durch.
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

/** Für Eltern. Ohne Kinderprofil gibt es hier nichts zu regeln, und darum auch nichts zu sehen. */
@Composable
internal fun GameSettings(room: GameRoom) {
    val graph = LocalContext.current.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
    if (family.children.isEmpty() || family.active.child) return
    val gate = rememberTvGate()
    var open by remember { mutableStateOf<Profile?>(null) }
    Part("Spielen")
    family.children.forEach { kid -> TvEntry("spielzeit/${kid.id}", "Spielzeit für ${kid.name}", room.allotment(kid.id).summary()) { gate { open = kid } } }
    Text(RULES + if (family.pin == null) " $NO_PIN" else "", Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = quiet)
    open?.let { kid ->
        val time = room.allotment(kid.id)
        val days = Allotment.CHOICES.map { m -> TvAction(null, if (m == 0) "Aus" else "${choice(m)} am Tag", OFF_TEXT.takeIf { m == 0 }, time.limit == m) { room.time.limit(kid.id, m) } }
        TvMenu("Spielzeit für ${kid.name}", (if (time.limit > 0) listOf(TvAction(R.drawable.ic_timer, TEN, TEN_TEXT) { room.time.tenMore(kid.id) }) else emptyList()) + days) { open = null }
    }
}
