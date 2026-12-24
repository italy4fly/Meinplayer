package app.meinplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.meinplayer.R
import app.meinplayer.core.ContentType
import app.meinplayer.data.Library
import app.meinplayer.data.LoadState
import app.meinplayer.data.SessionState
import app.meinplayer.graph
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.Status

@Composable
fun Root(inPip: Boolean) {
    val graph = LocalContext.current.graph
    val session by graph.repository.session.collectAsStateWithLifecycle()
    val play by graph.player.state.collectAsStateWithLifecycle()
    val expanded by graph.player.expanded.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (session) {
            SessionState.Starting -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            SessionState.LoggedOut -> LoginScreen()
            is SessionState.LoggedIn -> {
                val showPlayer = expanded && play.item != null
                // Bleibt auch unter dem Player bestehen, sonst wären alle Listen danach wieder oben.
                MainScreen(play, showPlayer)
                if (showPlayer) {
                    // Vor dem Player, damit dessen eigene Zurück-Behandlung (Sperre, Senderliste) Vorrang hat.
                    BackHandler { graph.player.collapse() }
                    PlayerScreen(play, inPip)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(play: PlayState, covered: Boolean, nav: NavViewModel = viewModel()) {
    val graph = LocalContext.current.graph
    val library by graph.repository.library.collectAsStateWithLifecycle()
    val load by graph.repository.load.collectAsStateWithLifecycle()
    val screen = nav.stack.lastOrNull()
    val pages = rememberSaveableStateHolder()
    BackHandler(nav.canGoBack && !covered) { nav.back() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(title(screen, nav.tab), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { if (screen != null) ActionIcon(R.drawable.ic_back, "Zurück") { nav.back() } },
                actions = {
                    CastButton()
                    if (screen == null) ActionIcon(R.drawable.ic_settings, "Einstellungen") { nav.open(Screen.Settings) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Column {
                if (play.item != null) MiniPlayer(play)
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(nav.tab == t && screen == null, { nav.select(t) }, { AppIcon(t.icon, null) }, label = { Text(t.label, maxLines = 1) })
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val lib = library
            if (load.loading && lib != null) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
            if (load.error != null && lib != null && !lib.isEmpty) Banner(load.error!!) { graph.repository.refresh() }
            // Eigener Zustand je Seite: Beim Zurückkehren steht die Liste noch an derselben Stelle.
            pages.SaveableStateProvider(screen?.toString() ?: nav.tab.name) {
                when {
                    screen == Screen.Settings -> SettingsScreen(nav)
                    screen is Screen.Categories -> CategoriesScreen(screen.type)
                    lib == null || lib.isEmpty -> EmptyLibrary(load, ready = lib != null, nav)
                    screen != null -> Detail(screen, lib)
                    else -> when (nav.tab) {
                        Tab.HOME -> HomeScreen(lib, nav)
                        Tab.LIVE -> LiveScreen(lib, nav)
                        Tab.MOVIES -> MoviesScreen(lib, nav)
                        Tab.SERIES -> SeriesScreen(lib, nav)
                        Tab.SEARCH -> SearchScreen(lib, nav)
                    }
                }
            }
        }
    }
}

private fun title(screen: Screen?, tab: Tab) = when (screen) {
    null -> if (tab == Tab.HOME) "MeinPlayer" else tab.label
    Screen.Settings -> "Einstellungen"
    is Screen.Categories -> "Kategorien"
    is Screen.Guide -> "Programm"
    else -> ""
}

@Composable
private fun Detail(screen: Screen, library: Library) {
    val gone = @Composable { Message(R.drawable.ic_error, "Nicht mehr verfügbar", "Der Anbieter hat diesen Inhalt entfernt.") }
    when (screen) {
        is Screen.MovieDetail -> library.movieById[screen.id]?.let { MovieDetailScreen(it) } ?: gone()
        is Screen.SeriesDetail -> library.seriesById[screen.id]?.let { SeriesDetailScreen(it) } ?: gone()
        is Screen.Guide -> library.channelByKey[screen.channelKey]?.let { GuideScreen(it, library.channels) } ?: gone()
        else -> Unit
    }
}

@Composable
private fun EmptyLibrary(load: LoadState, ready: Boolean, nav: NavViewModel) {
    val graph = LocalContext.current.graph
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        when {
            load.loading || load.error == null && !ready -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                CircularProgressIndicator()
                Text(load.step ?: "Inhalte werden vorbereitet …", style = MaterialTheme.typography.titleMedium)
                if (load.loading) Text("Beim ersten Mal kann das eine Minute dauern.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            load.error != null -> Message(R.drawable.ic_error, "Laden hat nicht geklappt", load.error, action = "Nochmal versuchen") { graph.repository.refresh() }
            else -> Message(
                R.drawable.ic_filter, "Keine deutschen Inhalte erkannt",
                "Dein Anbieter benennt sie vielleicht ungewöhnlich. Schalte die passenden Kategorien selbst frei.", action = "Kategorien öffnen",
            ) { nav.open(Screen.Categories(ContentType.LIVE)) }
        }
    }
}

@Composable
private fun Banner(text: String, onRetry: () -> Unit) = Row(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(text, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
    TextButton(onRetry) { Text("Erneut") }
}

/** Kleine Leiste, solange etwas auf dem Fernseher läuft oder auf dem Handy pausiert ist. */
@Composable
private fun MiniPlayer(play: PlayState) {
    val controller = LocalContext.current.graph.player
    val item = play.item ?: return
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClickLabel = "Player öffnen") { controller.expanded.value = true }) {
        if (play.durationMs > 0 && !item.isLive) LinearProgressIndicator({ (play.positionMs.toFloat() / play.durationMs).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(2.dp), drawStopIndicator = {})
        Row(Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(item.art, "", Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        play.status == Status.ERROR -> "Fehler – antippen für Details"
                        play.device != null -> "Auf ${play.device}"
                        else -> "Auf dem Handy weiterschauen"
                    },
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (play.status == Status.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
            if (item is Playable.Live && play.casting) ActionIcon(R.drawable.ic_next, "Nächster Sender") { controller.step(1) }
            if (play.status == Status.LOADING) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
            else ActionIcon(if (play.status == Status.PLAYING) R.drawable.ic_pause else R.drawable.ic_play, if (play.status == Status.PLAYING) "Pause" else "Abspielen") {
                if (!play.casting) controller.expanded.value = true
                controller.togglePlay()
            }
            ActionIcon(R.drawable.ic_close, "Beenden") { controller.stop() }
        }
    }
}
