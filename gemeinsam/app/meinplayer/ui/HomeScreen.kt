package app.meinplayer.ui

import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.lazy.LazyListScope
import app.meinplayer.V4
import app.meinplayer.TAP
import app.meinplayer.appGraph
import app.meinplayer.playback.episodeName
import app.meinplayer.playback.episodeShort
import app.meinplayer.rememberElsewhere
import app.meinplayer.rememberDownloads
import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.meinplayer.R
import app.meinplayer.rememberThemes
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Suggestion
import app.meinplayer.core.Title
import app.meinplayer.data.Family
import app.meinplayer.data.Library
import app.meinplayer.data.Profile
import kotlinx.coroutines.launch
import java.time.LocalTime

fun greeting(profile: Profile, hour: Int = LocalTime.now().hour): String {
    val hello = when (hour) { in 5..10 -> "Guten Morgen"; in 11..16 -> "Hallo"; else -> "Guten Abend" }
    return if (profile.name == Family.DEFAULT_NAME) hello else "$hello, ${profile.name}"
}

/** Darunter zeigt die Startseite unter Bühne und „Weiterschauen“ nichts mehr von dem, was gerade läuft. Grosse Schrift braucht entsprechend mehr. */
private val LOW = 760.dp

/** Der eine große Vorschlag ganz oben. */
private sealed interface Hero {
    val name: String
    val art: String? get() = null
    data class Continue(val resume: Resume) : Hero { override val name get() = resume.name; override val art get() = resume.movie?.poster ?: resume.series?.poster }
    data class Habit(val channel: LiveChannel, val usual: Boolean = true) : Hero { override val name get() = channel.name; override val art get() = channel.logo }
    data class Pick(val suggestion: Suggestion) : Hero { override val name get() = suggestion.title.name; override val art get() = suggestion.title.poster }
    data object Welcome : Hero { override val name get() = "MeinPlayer" }

    /** Derselbe Vorschlag, auch wenn der Film inzwischen weiter ist. Neben dem kleinen Bild ändert sich das alle zehn Sekunden. */
    val same: Any get() = if (this is Continue) resume.key else this
}

@Composable
fun HomeScreen(library: Library, nav: NavViewModel, covered: Boolean) {
    CountRebuild("Startseite")
    val graph = appGraph()
    val user by graph.user.data.whileSeen()
    val family by graph.user.family.whileSeen()
    val (picks, resume, mine, suggestions, similar, favorites, myList) = rememberHome(library, nav, covered)

    val newcomer = user.progress.isEmpty() && user.favorites.isEmpty() && user.recentChannels.isEmpty()
    val heroes = remember(picks, suggestions, resume) {
        val fresh = resume.firstOrNull()?.takeIf { !it.progress.finished && System.currentTimeMillis() - it.progress.updatedAt < 72 * 3_600_000L }
        if (picks == null && fresh == null) emptyList() else (
            listOfNotNull(Hero.Welcome.takeIf { newcomer && !V4 }, fresh?.let(Hero::Continue), picks?.habits?.firstOrNull()?.let(Hero::Habit)) +
                // Vorschläge aus beiden Reihen, damit der zweite Tipp nicht immer aus derselben Ecke kommt.
                (suggestions.take(3) + similar.take(2)).map(Hero::Pick)
            ).take(5)
    }
    val hero = heroes.getOrNull(if (heroes.isEmpty()) 0 else nav.heroIndex % heroes.size)
    val mood = rememberMood(hero?.name.orEmpty(), hero?.art)
    LaunchedEffect(mood, hero) { nav.glow = mood.takeIf { hero != null } }

    var options by remember { mutableStateOf<Pair<String, SheetAction>?>(null) }
    fun suggestionOptions(t: Title) { options = t.name to SheetAction(R.drawable.ic_visibility_off, "Nicht mehr vorschlagen") { graph.user.dismiss(t.key) } }

    fun resumeOptions(r: Resume) {
        options = r.name to SheetAction(R.drawable.ic_close, "Aus Weiterschauen entfernen") { if (r.series != null) graph.user.hideSeries(r.series.id) else graph.user.clearProgress(r.key) }
    }

    val expiry = rememberExpiry()
    val elsewhere = rememberElsewhere()
    val themes = rememberThemes(library, nav, covered)
    val downloads = rememberDownloads { nav.open(Screen.Downloads) }
    // Seit 4.0 kommt der Inhalt zuerst, und darunter steht höchstens ein Hinweis auf einmal.
    val hint = if (!V4) null else when {
        expiry != null -> Notice.EXPIRY
        // Was anderswo läuft, ist gerade wichtiger als jeder Hinweis, der auch morgen noch gilt.
        elsewhere != null -> null
        newcomer && WELCOME !in user.dismissed -> Notice.WELCOME
        family.profiles.size == 1 && !family.introSeen -> Notice.FAMILY
        else -> null
    }
    // Hat ein Kind nur ein, zwei Sender, wäre die Liste daneben fast leer. Dann bleibt es bei der Reihe, und auch neben einer zweiten App: Der Knopf hätte sonst keinen Platz für sein Wort.
    val stage = LocalStage.current?.takeIf { LocalRoom.current == Room.WIDE && library.channels.size >= 3 && it.left >= 300.dp }
    // Beim Schauen am Fernseher bleibt die Startseite offen: Was man eben einschaltet, soll dort nicht unter dem Finger den Platz wechseln.
    val order = remember(library, picks, favorites, covered) { (mine + library.channels.take(12)).distinctBy { it.key } }
    val state = rememberLazyListState()
    // Kommt oben ein neuer Abschnitt dazu, würde die Liste sonst an der alten Stelle kleben und ihn verstecken.
    val sections = listOf(hero == null, resume.isEmpty(), mine.isEmpty(), suggestions.isEmpty(), myList.isEmpty())
    remember(sections) { if (state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0); sections }
    fun LazyListScope.live() {
        // Auf der Bühne steht das schon.
        if (stage != null) return
        if (mine.isNotEmpty()) row("Jetzt auf deinen Sendern", mine, { it.key }, "Alle", { nav.liveCategory = if (favorites.isEmpty()) null else FAVORITES; nav.browse(Tab.LIVE) }) {
            NowCard(it) { graph.player.playLive(it, library.channels) }
        } else if (library.channels.isNotEmpty()) row("Jetzt im Fernsehen", library.channels.take(12), { it.key }, "Alle Sender", { nav.liveCategory = null; nav.browse(Tab.LIVE) }) {
            NowCard(it) { graph.player.playLive(it, library.channels) }
        }
    }
    // Auf kleinen Handys reicht der Platz unter der Bühne nur für eine Reihe. Was man zuletzt schaute, steht schon auf der Bühne: Dann kommt zuerst, was gerade läuft,
    // noch vor einem Hinweis, der auch morgen gilt. „Anderer Vorschlag“ ändert daran nichts, sonst sprängen die Reihen unter dem Finger.
    val liveFirst = (resume.isEmpty() || heroes.any { it is Hero.Continue }) && LocalRoom.current == Room.USUAL && with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height - WindowInsets.safeDrawing.let { it.getTop(this) + it.getBottom(this) }).toDp() / fontScale } < LOW
    LazyColumn(Modifier.fillMaxSize(), state, contentPadding = screenPadding()) {
        if (stage != null) item(key = "hero") {
            // Findet sich gar kein Vorschlag, steht dort, was gerade läuft.
            val shown = hero ?: if (picks != null) Hero.Habit(order.first(), usual = false) else null
            Row(Modifier.fillMaxWidth().padding(top = 4.dp).height(stage.height)) {
                Box(Modifier.width(stage.left).padding(start = 16.dp, end = 8.dp)) {
                    if (shown == null) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(RoundStage)).background(MaterialTheme.colorScheme.surfaceContainer))
                    else HeroCard(shown, library, nav, if (heroes.size > 1) ({ nav.heroIndex++ }) else null, tall = true, filling = true) {
                        when (shown) { is Hero.Continue -> resumeOptions(shown.resume); is Hero.Pick -> suggestionOptions(shown.suggestion.title); else -> Unit }
                    }
                }
                val onStage = (shown as? Hero.Habit)?.channel?.key
                val now = remember(order, onStage) { order.filter { it.key != onStage } }
                NowList(now, stage.height, Modifier.weight(1f).padding(start = 8.dp, end = 16.dp), onAll = { nav.liveCategory = if (favorites.isEmpty()) null else FAVORITES; nav.browse(Tab.LIVE) }, onGuide = { nav.open(Screen.Guide(it.key)) }) {
                    graph.player.playLive(it, library.channels)
                }
            }
        } else if (hero != null) item(key = "hero") {
            HeroCard(hero, library, nav, if (heroes.size > 1) ({ nav.heroIndex++ }) else null, tall = V4) {
                when (hero) { is Hero.Continue -> resumeOptions(hero.resume); is Hero.Pick -> suggestionOptions(hero.suggestion.title); else -> Unit }
            }
        }
        if (elsewhere != null) item(key = "anderswo") { elsewhere() }
        expiry?.let { (name, at) -> item(key = "ablauf") { ExpiryHint(name, at) { graph.user.expirySeen(at) } } }
        if (liveFirst) live()
        if (hint == Notice.WELCOME) item(key = "willkommen") {
            SmallHint(R.drawable.ic_favorite_border, "Deine Startseite lernt dich kennen", "$TAP bei Sendern, Filmen und Serien auf das Herz.", { graph.user.dismiss(WELCOME) })
        }
        if (hint == Notice.FAMILY) item(key = "familie") {
            SmallHint(R.drawable.ic_person, "Für die ganze Familie", "Leg für jeden ein eigenes Profil an.", { graph.user.introSeen() }) { graph.user.introSeen(); nav.open(Screen.EditProfile(null)) }
        }
        if (!V4 && family.profiles.size == 1 && !family.introSeen) item(key = "familie") {
            FamilyHint(onLater = { graph.user.introSeen() }) { graph.user.introSeen(); nav.open(Screen.EditProfile(null)) }
        }
        // Das Einzige, was offen ist, steht schon groß darüber.
        if (resume.size > 1 || resume.isNotEmpty() && heroes.none { it is Hero.Continue }) row("Weiterschauen", resume, { it.key }) { r ->
            val subtitle = r.progress.episode?.let { if (r.progress.finished) "Nächste Folge" else episodeShort(r.progress.season, it) } ?: r.remaining
            PosterCard(
                r.name, r.movie?.poster ?: r.series?.poster, subtitle, r.progress.fraction.takeIf { !r.progress.finished }, Modifier.width(posterWidth), if (bigLetters) 2 else 1,
                onLongClick = { resumeOptions(r) }, spoken = r.progress.episode?.takeIf { !r.progress.finished }?.let { episodeName(r.progress.season, it) },
            ) { nav.open(r.screen) }
        }
        // Solange nichts da ist, steht der Weg dorthin nur ganz unten.
        if (downloads?.first == true) item(key = "downloads") { downloads.second() }
        if (!liveFirst) live()
        if (suggestions.isNotEmpty()) row(if (picks?.suggestions?.personal == true) "Für dich" else "Zum Entdecken", suggestions, { it.title.key }) { s ->
            SuggestionCard(s, nav) { suggestionOptions(s.title) }
        }
        val seed = picks?.suggestions?.seed
        if (seed != null && similar.isNotEmpty()) row("Weil du „${seed.name}“ gesehen hast", similar, { it.title.key }) { s ->
            TitleCard(s.title, s.title.year?.toString(), 1, nav) { suggestionOptions(s.title) }
        }
        if (myList.isNotEmpty()) row("Meine Liste", myList, { it.key }) { TitleCard(it, it.year?.toString(), 1, nav, null) }
        if (library.movies.isNotEmpty()) row("Neue Filme", library.movies.take(20), { it.id }, "Alle", { nav.movieCategory = null; nav.browse(Tab.MOVIES) }) {
            MovieCard(it, user, Modifier.width(posterWidth)) { nav.open(Screen.MovieDetail(it.id)) }
        }
        if (library.series.isNotEmpty()) row("Neue Serien & Folgen", library.series.take(20), { it.id }, "Alle", { nav.seriesCategory = null; nav.browse(Tab.SERIES) }) {
            SeriesCard(it, Modifier.width(posterWidth)) { nav.open(Screen.SeriesDetail(it.id)) }
        }
        // Ganz unten: Themenreihen laden zum Stöbern ein, aber nie auf Kosten dessen, was man schon angefangen hat.
        themes.forEach { t -> row(t.title, t.titles, { it.key }, note = t.note) { TitleCard(it, it.year?.toString(), 1, nav) { suggestionOptions(it) } } }
        if (downloads?.first == false) item(key = "downloads") { downloads.second() }
        item(key = "marke") { Box(Modifier.fillMaxWidth().padding(top = 32.dp), Alignment.Center) { PoweredBy() } }
    }
    options?.let { (title, action) -> ActionSheet(title, listOf(action)) { options = null } }
}

private fun open(title: Title, nav: NavViewModel) = nav.open(title.movie?.let { Screen.MovieDetail(it.id) } ?: Screen.SeriesDetail(title.series!!.id))

@Composable
private fun TitleCard(t: Title, subtitle: String?, lines: Int, nav: NavViewModel, onLongClick: (() -> Unit)?) =
    PosterCard(t.name, t.poster, subtitle, null, Modifier.width(posterWidth), lines, onLongClick) { open(t, nav) }

@Composable
private fun SuggestionCard(s: Suggestion, nav: NavViewModel, onLongClick: () -> Unit) = TitleCard(s.title, s.reason, 2, nav, onLongClick)

/** @param filling neben der Liste: Dann gibt die Bühne die Höhe vor, sonst richtet sie sich nach Bildschirm und Text */
@Composable
private fun HeroCard(hero: Hero, library: Library, nav: NavViewModel, onNext: (() -> Unit)?, tall: Boolean = false, filling: Boolean = false, onOptions: () -> Unit) {
    val graph = appGraph()
    val scope = rememberCoroutineScope()
    var busy by remember(hero.same) { mutableStateOf(false) }
    val now = rememberNow()
    val program = if (hero is Hero.Habit) rememberPrograms(hero.channel).firstOrNull { now in it.start until it.end } else null

    /** Die Folge direkt starten; klappt das ohne Netz nicht, führt der Knopf wenigstens zur Serie. */
    fun continueSeries(r: Resume) {
        if (busy) return
        busy = true
        scope.launch {
            val show = graph.repository.showOf(r)
            busy = false
            if (show != null) graph.player.playEpisode(show) else nav.open(r.screen)
        }
    }

    val reason: String; val title: String; val meta: String?; val poster: String?; val action: String; val onAction: () -> Unit
    var onOpen: (() -> Unit)? = null
    var progress: Float? = null
    when (hero) {
        is Hero.Continue -> {
            val r = hero.resume
            reason = "Mach da weiter, wo du warst"; title = r.name; poster = r.movie?.poster ?: r.series?.poster
            meta = listOfNotNull(r.progress.episode?.let { episodeName(r.progress.season, it) }, r.remaining).joinToString("  ·  ")
            progress = r.progress.fraction; action = "Weiterschauen"; onOpen = { nav.open(r.screen) }
            onAction = { r.movie?.let { graph.player.playMovie(it) } ?: continueSeries(r) }
        }
        is Hero.Habit -> {
            reason = if (hero.usual) "Schaust du oft um diese Zeit" else "Läuft gerade"; title = program?.title ?: hero.channel.name; poster = null
            meta = if (program != null) "${hero.channel.name}  ·  bis ${clock(program.end)} Uhr" else null
            progress = program?.progress(now); action = "Einschalten"; onAction = { graph.player.playLive(hero.channel, library.channels) }
        }
        is Hero.Pick -> {
            val t = hero.suggestion.title
            reason = hero.suggestion.reason; title = t.name; poster = t.poster
            meta = listOfNotNull(if (t.movie != null) "Film" else "Serie", t.year?.toString()).joinToString("  ·  ")
            action = "Ansehen"; onAction = { open(t, nav) }; onOpen = onAction
        }
        Hero.Welcome -> {
            reason = "Schön, dass du da bist"; title = "Deine Startseite lernt dich kennen"; poster = null
            meta = "$TAP bei Sendern, Filmen und Serien auf das Herz. Dann passen die Vorschläge bald zu dir."
            action = "Zu den Sendern"; onAction = { nav.liveCategory = null; nav.browse(Tab.LIVE) }
        }
    }

    val fade = remember(hero.same) { Animatable(0.25f) }
    LaunchedEffect(fade) { fade.animateTo(1f, tween(280)) }
    val shape = RoundedCornerShape(if (V4) RoundStage else 24.dp)
    val buttons = @Composable { modifier: Modifier ->
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // In der schmalen Hälfte zählt jeder Punkt Breite: Das Wort soll ganz dastehen.
            val narrow = bigLetters || LocalRoom.current != Room.USUAL
            Button(onAction, Modifier.weight(1f).height(52.dp), colors = mainButton(), contentPadding = if (narrow) PaddingValues(horizontal = 12.dp) else ButtonDefaults.ContentPadding) {
                if (busy) Spinner(Modifier.size(22.dp), LocalContentColor.current, 2.dp)
                else {
                    // Bei sehr großer Schrift zählt das Wort mehr als das Symbol.
                    if (LocalDensity.current.fontScale < 1.3f) { AppIcon(R.drawable.ic_play, null, Modifier.size(22.dp)); Spacer(Modifier.width(8.dp)) }
                    Text(action, maxLines = 1, overflow = TextOverflow.Ellipsis, autoSize = if (narrow) fitting(LocalTextStyle.current) else null)
                }
            }
            if (onNext != null) FilledTonalIconButton(
                onNext, Modifier.size(52.dp).rim(CircleShape), colors = IconButtonDefaults.filledTonalIconButtonColors(GlassStrong, Color.White),
            ) { AppIcon(R.drawable.ic_refresh, "Anderer Vorschlag") }
        }
    }
    if (tall) {
        // Neben der Liste füllt die Bühne ihren Platz. Auf dem Handy ist sie knapp vier Zehntel des Bildschirms hoch und wächst mit grosser Schrift.
        val low = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
        val mood = rememberMood(hero.name, hero.art).softly()
        // Unten so dunkel, dass die Schrift auf jedem Plakat gleich gut zu lesen ist.
        val ground = lerp(mood.bottom, MaterialTheme.colorScheme.surfaceContainerLowest, 0.90f)
        Box((if (filling) Modifier else Modifier.padding(horizontal = 16.dp, vertical = 4.dp)).then(onOpen?.let { Modifier.pressable(shape, onOptions, "Optionen", it) } ?: Modifier.clip(shape))
            .then(if (filling) Modifier.fillMaxSize() else Modifier.fillMaxWidth().heightIn(min = (low * 0.38f).coerceIn(232.dp, 400.dp))).cover(hero.name, mood).rim(shape)
            // Als ein Bild gerundet, sonst blitzt ein helles Plakat an den Ecken unter dem dunklen Grund hervor.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            if (poster != null) Box(Modifier.matchParentSize()) {
                // Ein Plakat ist schmal und hoch. Es füllt die Bühne immer ganz, sonst endete ein helles mitten hinter der Schrift.
                Artwork(poster, title, Modifier.layout { image, room ->
                    val p = image.measure(Constraints.fixed(room.maxWidth, maxOf(room.maxHeight, room.maxWidth * 3 / 2)))
                    layout(room.maxWidth, room.maxHeight) { p.place(0, (room.maxHeight - p.height) / 5) }
                })
            }
            else if (hero is Hero.Habit && filling) ChannelLogo(hero.channel, Modifier.padding(20.dp).size(112.dp, 72.dp))
            // Aufgestellt und mit grosser Schrift zählt jede Zeile: Der Knopf muss ganz bleiben.
            val tight = (LocalStage.current?.height?.takeIf { filling } ?: 999.dp) / LocalDensity.current.fontScale < 300.dp
            // Der dunkle Grund hängt am Text und nicht an der Karte. So trägt er auch einen langen Titel in grosser Schrift.
            Column(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().drawBehind {
                    // Weit und weich: Die Landschaft läuft bis zu den Knöpfen weiter. Hinter der ersten Zeile reicht es auch auf einem weissen Plakat.
                    val up = 130.dp.toPx(); val all = size.height + up; val at = up / all
                    if ("held" !in without) drawRect(Brush.verticalGradient(0f to ground.copy(alpha = 0f), 0.35f * at to ground.copy(alpha = 0.10f), 0.7f * at to ground.copy(alpha = 0.38f), at to ground.copy(alpha = 0.66f), (at + 1f) / 2 to ground.copy(alpha = 0.75f), 1f to ground.copy(alpha = 0.86f), startY = -up, endY = size.height), Offset(0f, -up), Size(size.width, all))
                }.graphicsLayer { alpha = fade.value }.padding(20.dp), Arrangement.spacedBy(6.dp),
            ) {
                // Auf dem Handy steht das Logo in der Reihe, über dem dunklen Grund und nie unter der Schrift.
                if (hero is Hero.Habit && !filling) ChannelLogo(hero.channel, Modifier.padding(bottom = 6.dp).size(96.dp, 62.dp))
                if (hero is Hero.Habit && program != null) LiveBadge(Modifier.padding(bottom = 2.dp))
                Text(reason, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = if (tight) 1 else 2, overflow = TextOverflow.Ellipsis, autoSize = if (tight) fitting(MaterialTheme.typography.labelLarge) else null)
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!meta.isNullOrEmpty()) Text(meta, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.92f), maxLines = if (tight) 1 else 2, overflow = TextOverflow.Ellipsis)
                progress?.let { Bar(it, Modifier.padding(top = 6.dp).clip(CircleShape), Color.White.copy(alpha = 0.2f)) }
                buttons(Modifier.padding(top = 10.dp))
            }
        }
        return
    }
    val outer = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
    Box((onOpen?.let { outer.pressable(shape, onOptions, "Optionen", it) } ?: outer.clip(shape)).border(1.dp, Hairline, shape).ambience(rememberMood(hero.name, hero.art).softly()).heightIn(min = 248.dp)) {
        // Ohne Bild füllt ein großer, fast unsichtbarer Anfangsbuchstabe die Fläche.
        if (poster == null) Text(
            title.take(1), Modifier.align(Alignment.TopEnd).padding(end = 20.dp).graphicsLayer { alpha = 0.06f * fade.value }.clearAndSetSemantics { }, color = Color.White,
            style = MaterialTheme.typography.displayLarge.copy(fontSize = MaterialTheme.typography.displayLarge.fontSize * 3.2f, lineHeight = MaterialTheme.typography.displayLarge.lineHeight * 3.2f), fontWeight = FontWeight.Black,
        )
        Column(Modifier.graphicsLayer { alpha = fade.value }.padding(20.dp).heightIn(min = 208.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(reason, style = MaterialTheme.typography.labelLarge, color = if (V4) OnStage else MaterialTheme.colorScheme.primary)
                    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (!meta.isNullOrEmpty()) Text(meta, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
                }
                if (poster != null) Artwork(poster, title, Modifier.width(if (LocalRoom.current == Room.WIDE) 136.dp else 108.dp).aspectRatio(2f / 3f).clip(cardShape).border(1.dp, Hairline, cardShape))
            }
            Column {
                Spacer(Modifier.height(16.dp))
                progress?.let { Bar(it, Modifier.padding(bottom = 14.dp).clip(CircleShape), Color.White.copy(alpha = 0.2f)) }
                buttons(Modifier.narrow())
            }
        }
    }
}

/** Was läuft hier gerade? Der Sendername führt, denn ein Programm liefert nicht jeder Anbieter. */
@Composable
private fun NowCard(channel: LiveChannel, onClick: () -> Unit) {
    val now = rememberNow()
    val current = rememberPrograms(channel).firstOrNull { now in it.start until it.end }
    var logo by remember(channel.logo) { mutableStateOf(false) }
    Column(Modifier.width(if (LocalRoom.current == Room.WIDE) 248.dp else 224.dp).heightIn(min = 132.dp).pressable(cardShape, onClick = onClick).pane(cardShape).padding(14.dp), Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Immer in voller Größe laden, aber erst Platz beanspruchen, wenn es das Logo wirklich gibt.
            if (channel.logo != null) Box(Modifier.layout { image, _ ->
                val p = image.measure(Constraints.fixed(44.dp.roundToPx(), 28.dp.roundToPx()))
                if (logo) layout(p.width + 10.dp.roundToPx(), p.height) { p.place(0, 0) } else layout(0, 0) { p.place(0, 0) }
            }) {
                coil3.compose.AsyncImage(channel.logo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, onSuccess = { logo = true }, onError = { logo = false })
            }
            Text(channel.name, Modifier.weight(1f), style = if (current != null) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (current != null) Column {
            Text(current.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
            Text("noch ${minutes((current.end - now).toInt().coerceAtLeast(60))}", Modifier.padding(top = 2.dp, bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f))
            Bar(current.progress(now), Modifier.clip(CircleShape), Color.White.copy(alpha = 0.2f))
        }
    }
}

/** Neben der Bühne: was jetzt läuft, eine Zeile je Sender. Antippen schaltet ein. */
@Composable
private fun NowList(channels: List<LiveChannel>, height: Dp, modifier: Modifier, onAll: () -> Unit, onGuide: (LiveChannel) -> Unit, onPlay: (LiveChannel) -> Unit) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    // So viele, wie ganz hineinpassen: Eine halbe Zeile am Rand sähe nach Versehen aus.
    val count = ((height - 68.dp * scale) / (68.dp * scale)).toInt().coerceIn(2, 6)
    Column(modifier.fillMaxHeight().pane(RoundedCornerShape(RoundStage)).padding(bottom = 8.dp)) {
        SectionTitle("Jetzt im Fernsehen", action = "Alle", onAction = onAll)
        channels.take(count).forEach { c -> key(c.key) { NowRow(c, Modifier.weight(1f), { onGuide(c) }) { onPlay(c) } } }
        repeat(count - channels.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun NowRow(channel: LiveChannel, modifier: Modifier, onGuide: () -> Unit, onClick: () -> Unit) {
    val now = rememberNow()
    val programs = rememberKnownPrograms(channel)
    val current = programs?.firstOrNull { now in it.start until it.end }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.fillMaxWidth().combinedClickable(null, TouchIndication(true), onClickLabel = "Einschalten", onClick = onClick, onLongClick = onGuide, onLongClickLabel = "Programm zeigen").padding(horizontal = 16.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        // Der Name steht daneben; vorgelesen wird er nur einmal.
        ChannelLogo(channel, Modifier.size(64.dp, 42.dp).clearAndSetSemantics { })
        Column(Modifier.weight(1f)) {
            Text(
                if (current != null) "${channel.name}  ·  noch ${minutes((current.end - now).toInt().coerceAtLeast(60))}" else channel.name,
                style = MaterialTheme.typography.labelMedium, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis,
                autoSize = if (bigLetters) fitting(MaterialTheme.typography.labelMedium) else null,
            )
            Text(
                current?.title ?: if (programs == null) "" else "Keine Programmangaben", Modifier.padding(top = 1.dp),
                style = MaterialTheme.typography.titleMedium, color = if (current != null) MaterialTheme.colorScheme.onSurface else quiet, overflow = TextOverflow.Ellipsis,
                // Bei grosser Schrift stehen weniger Zeilen da, dafür ist hier Platz für den ganzen Titel.
                maxLines = if (LocalDensity.current.fontScale >= 1.3f) 2 else 1,
            )
            if (current != null) Bar(current.progress(now), Modifier.padding(top = 5.dp).height(3.dp).clip(CircleShape), MaterialTheme.colorScheme.surfaceContainerHighest)
        }
    }
}

/** Bei sehr grosser Schrift lieber eine Spur kleiner als ein Wort mit Punkten am Ende. */
internal fun fitting(style: TextStyle) = TextAutoSize.StepBased(style.fontSize * 0.7f, style.fontSize, 0.5.sp)

private enum class Notice { EXPIRY, WELCOME, FAMILY }

/** Steht zwischen dem, was nicht mehr vorgeschlagen werden soll, und bleibt damit auf allen Geräten weggetippt. */
internal const val WELCOME = "hinweis:willkommen"

/** Ein kleiner Hinweis. Er drängt sich nicht vor den Inhalt und lässt sich wegtippen. */
@Composable
private fun SmallHint(icon: Int, title: String, text: String, onClose: () -> Unit, onOpen: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(RoundCard)
    val wide = LocalRoom.current == Room.WIDE
    Row(
        Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp).fillMaxWidth().pane(shape)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(icon, null, Modifier.size(22.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // In einer schmalen Spalte bliebe daneben kein Platz für den Satz.
            if (onOpen != null && !wide) TextButton(onOpen, Modifier.layout { m, c -> m.measure(c).let { p -> layout(p.width - 12.dp.roundToPx(), p.height) { p.place(-12.dp.roundToPx(), 0) } } }) { Text("Profil anlegen") }
        }
        if (onOpen != null && wide) TextButton(onOpen) { Text("Profil anlegen") }
        ActionIcon(R.drawable.ic_close, "Hinweis schliessen", tint = MaterialTheme.colorScheme.onSurfaceVariant, onClick = onClose)
    }
}

@Composable
private fun FamilyHint(onLater: () -> Unit, onCreate: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp).fillMaxWidth().pane(shape).padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
        Text("Für die ganze Familie", style = MaterialTheme.typography.titleMedium)
        Text(
            "Eigene Vorschläge für deinen Partner oder deine Partnerin, ein sicherer Bereich für die Kinder.", Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.align(Alignment.End)) {
            TextButton(onLater) { Text("Später") }
            TextButton(onCreate) { Text("Profil anlegen") }
        }
    }
}
