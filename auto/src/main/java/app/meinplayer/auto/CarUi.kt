package app.meinplayer.auto

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.meinplayer.draht.Area
import app.meinplayer.draht.Home
import app.meinplayer.draht.Item
import app.meinplayer.draht.Phase
import app.meinplayer.draht.Why

/** Alles auf der Anzeige im Auto; [video] ist das eigentliche Bild, in den Tests ein Standbild. */
@Composable
internal fun CarScreen(session: Session, info: Info, video: @Composable () -> Unit) = CarTheme(session.lists.home.value?.who?.child == true) {
    // Eine grosse Schrift am Handy gilt auch im Auto und würde dort die Knöpfe sprengen; die Schrift hier ist schon gross.
    val density = LocalDensity.current
    // Behält je Seite, wie weit gerollt war.
    val places = rememberSaveableStateHolder()
    CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(1f, density.fontScale))) {
        Box(Modifier.fillMaxSize().then(if (session.page == Page.FILM) Modifier.background(Color.Black) else Modifier.ground())) {
            if (session.page != Page.START && session.page != Page.LOCKED) BackHandler { session.back() }
            when (val page = session.page) {
                Page.START -> if (!session.inCar) OnPhonePage() else StartPage(session)
                Page.ROWS -> places.SaveableStateProvider("rows ${session.lists.area}") { RowsPage(session) }
                Page.MOVIE -> MoviePage(session)
                Page.SERIES -> SeriesPage(session)
                Page.LIVE -> places.SaveableStateProvider(page) { LivePage(session) }
                Page.WHO -> WhoPage(session)
                Page.FILM -> FilmPage(session, video)
                Page.TROUBLE -> TroublePage(session)
                Page.DONE -> DonePage(session)
                Page.LOCKED -> LockedPage(session, info)
            }
        }
    }
}

/** Ein Satz in der Mitte, darunter höchstens ein paar Knöpfe. */
@Composable
private fun CalmPage(title: String?, text: String, small: String? = null, onBack: (() -> Unit)? = null, buttons: (@Composable () -> Unit)? = null) = Box(Modifier.fillMaxSize().safeDrawingPadding().padding(Gap)) {
    Column(Modifier.fillMaxSize().padding(horizontal = if (onBack != null) Touch else 0.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        if (title != null) Words(title, size = 36.sp, bold = true, lines = 2, center = true)
        Words(text, Modifier.widthIn(max = 720.dp), if (title == null) Bright else Soft, 28.sp, lines = 8, center = true)
        if (buttons != null) FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(Gap, Alignment.CenterHorizontally), Arrangement.spacedBy(Gap)) { buttons() }
        if (small != null) Words(small, Modifier.widthIn(max = 720.dp), Soft, lines = 4, center = true)
    }
    if (onBack != null) SignButton(Sign.BACK, "Zurück", onClick = onBack)
}

@Composable
private fun OnPhonePage() = CalmPage("Nur auf der Anzeige im Auto", "Auf dem Handy läuft hier kein Film. Öffne MeinPlayer Auto im geparkten Auto über Android Auto.")

// ---- Start ----

@Composable
private fun StartPage(session: Session) {
    val tie = session.link.tie; val slot = session.lists.home; val home = slot.value
    when {
        tie != Tie.READY -> CalmPage("MeinPlayer Auto", tie.text, buttons = tie.again?.let { { CarButton(it, main = true, big = true) { session.link.retry() } } })
        home == null -> CalmPage("MeinPlayer Auto", if (slot.failed) Tie.RESTARTING.text else Tie.SEARCHING.text, buttons = if (slot.failed) { { CarButton("Nochmal", main = true, big = true) { session.lists.home() } } } else null)
        home.phase == Phase.LOADING -> CalmPage("MeinPlayer Auto", home.text ?: Tie.SEARCHING.text)
        home.phase == Phase.LOGGED_OUT -> CalmPage("MeinPlayer Auto", home.text ?: "Melde dich am Handy in MeinPlayer an.") { CarButton("Nochmal prüfen", main = true, big = true) { session.lists.home() } }
        else -> ReadyPage(session, home)
    }
}

@Composable
private fun ReadyPage(session: Session, home: Home) = BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(Gap)) {
    val doors = listOfNotNull<Pair<String, () -> Unit>>(
        ("Serien" to { session.open(Area.SERIES) }).takeIf { home.series }, ("Filme" to { session.open(Area.MOVIES) }).takeIf { home.movies },
        ("Live-TV" to { session.openLive() }).takeIf { home.live }, ("Auf dem Handy" to { session.open(Area.PHONE) }).takeIf { home.phone },
    )
    val narrow = maxWidth < 700.dp; val width = maxWidth
    // Auf einer flachen Anzeige stehen die vier Knöpfe oben neben dem Profil, sonst lägen sie unter dem Rand.
    val flat = maxHeight < 400.dp && maxWidth > 900.dp
    val middle = (maxHeight - Touch - if (flat) 20.dp else Main + 44.dp).coerceIn(212.dp, 360.dp)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(20.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap), Alignment.CenterVertically) {
            Row(
                Modifier.height(Touch).widthIn(min = Touch, max = 340.dp).tile(shape = CircleShape).clickable(onClickLabel = "Wer schaut?", role = Role.Button) { session.openWho() }.padding(16.dp, 0.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) { Face(home.who.name, home.who.color, child = home.who.child); Words(home.who.name, bold = true) }
            if (doors.isNotEmpty()) home.text?.let { Words(it, Modifier.weight(1f), Soft, lines = 2) }
            if (flat) doors.forEach { (name, go) -> CarButton(name, Modifier.weight(1f), onClick = go) }
        }
        if (home.resume.isEmpty()) Box(Modifier.fillMaxWidth().height(middle), Alignment.Center) {
            Words(if (doors.isEmpty()) home.text ?: "Hier ist gerade nichts zum Schauen." else "Was möchtest du schauen?", size = 32.sp, bold = true, lines = 3, center = true)
        } else Row(Modifier.fillMaxWidth().height(middle), Arrangement.spacedBy(Gap)) {
            val poster = middle * 2 / 3; val room = ((width - 420.dp) / (poster + Gap)).toInt().coerceIn(0, 2)
            Latest(session, home.resume.first(), Modifier.weight(1f).fillMaxHeight())
            home.resume.drop(1).take(room).forEach { item -> Poster(session, item, Modifier.fillMaxHeight().aspectRatio(2 / 3f), "${item.title} weiterschauen") { session.start(item) } }
        }
        if (!flat) doors.chunked(if (narrow) 2 else 4).forEach { some -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap)) { some.forEach { (name, go) -> CarButton(name, Modifier.weight(1f).height(Main), onClick = go) } } }
        if (doors.isEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.Center) { CarButton("Nochmal", main = true, big = true) { session.lists.home() } }
    }
}

/** Das Neuste zum Weiterschauen, gross mit dem hellen Knopf. */
@Composable
private fun Latest(session: Session, item: Item, modifier: Modifier) = Row(
    modifier.clip(RoundedCornerShape(24.dp)).background(Brush.horizontalGradient(listOf(if (glasses === Warm) ChildTile.bottom else light(item.title).first, glasses.card))).border(1.dp, Rim, RoundedCornerShape(24.dp)),
) {
    Cover(session.lists, item.key, item.title, item.picture, Modifier.fillMaxHeight().aspectRatio(2 / 3f), item.fraction)
    Column(Modifier.weight(1f).fillMaxHeight().padding(20.dp, 12.dp), Arrangement.SpaceBetween) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Words(item.title, size = 26.sp, bold = true, lines = 2)
            item.line?.let { Words(it, color = Soft) }
        }
        // Der Balken steht wie bei den anderen auf dem Plakat: So bleibt dem Knopf ringsum Luft.
        CarButton("Weiterschauen", Modifier.fillMaxWidth(), light = true) { session.start(item) }
    }
}

@Composable
internal fun Poster(session: Session, item: Item, modifier: Modifier, name: String = item.title, onClick: () -> Unit) =
    Cover(session.lists, item.key, item.title, item.picture, modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = name }, item.fraction)

// ---- Wer schaut? ----

@Composable
private fun WhoPage(session: Session) {
    val home = session.lists.home.value
    if (home == null || home.who.child) return CalmPage(null, "Zum Wechseln nimm das Handy. Dort braucht es die Eltern-PIN.", onBack = session::back)
    val text = home.stuck ?: if (home.children.isEmpty()) "Es gibt kein Kinderprofil. Anlegen kannst du es am Handy." else "Der Wechsel gilt auch am Handy. Zurück geht es nur dort, mit der Eltern-PIN."
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(Gap), Arrangement.spacedBy(Gap)) {
        Header("Wer schaut?", session::back)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(Gap, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            if (home.stuck == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(Gap)) {
                home.children.forEach { c ->
                    Column(
                        Modifier.widthIn(min = 168.dp, max = 240.dp).heightIn(min = Main).tile(child = true).clickable(onClickLabel = "Profil wechseln", role = Role.Button) { session.child(c.id) }.padding(20.dp, 18.dp),
                        Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally,
                    ) { Face(c.name, c.color, 80.dp, true); Words(c.name, bold = true) }
                }
            }
            Words(if (session.lists.home.failed) Tie.RESTARTING.text else text, Modifier.widthIn(max = 720.dp), Soft, lines = 4, center = true)
        }
    }
}

// ---- Es geht nicht, zu Ende, gesperrt ----

@Composable
private fun TroublePage(session: Session) {
    val no = session.trouble ?: return; val child = session.lists.home.value?.who?.child == true
    val anyway = no.anyway && !child
    @Composable fun again(text: String = "Nochmal") = CarButton(text, main = true, big = true) { session.repeat() }
    CalmPage(
        session.title.ifEmpty { null }, no.text.ifEmpty { "Das ging gerade nicht." }, if (anyway) "„Trotzdem versuchen“ kann die Wiedergabe zu Hause unterbrechen." else null,
        if (no.why == Why.PROFILE) null else session::back,
    ) {
        when (no.why) {
            Why.PROFILE -> CarButton("OK", main = true, big = true) { session.home() }
            Why.PHONE -> again("Hier weiterschauen")
            Why.NOT_ALLOWED, Why.BEDTIME, Why.FORMAT -> CarButton("Zurück", main = true, big = true, onClick = session::back)
            Why.GONE -> if (session.live) { again(); CarButton("Andere Sender", big = true) { session.openLive() } } else CarButton("Zurück", main = true, big = true, onClick = session::back)
            Why.CASTING, Why.EXPIRED -> if (!no.phone) again()
            Why.BUSY -> if (!anyway && !no.phone) again()
            else -> again()
        }
        // Führt nichts anderes weiter, ist das der farbige Knopf.
        if (no.phone) CarButton("Auf dem Handy", main = no.why in setOf(Why.BUSY, Why.CASTING, Why.EXPIRED), big = true) { session.open(Area.PHONE) }
        if (anyway) CarButton("Trotzdem versuchen", big = true) { session.repeat(anyway = true) }
    }
}

/** Hier wartet nichts und zählt nichts herunter: Weiter geht es nur mit einem Tipp. */
@Composable
private fun DonePage(session: Session) {
    val done = session.done ?: return; val next = done.after
    CalmPage(done.title, if (next == null) "Zu Ende." else "Als Nächstes: ${next.title}" + (next.line?.let { " · $it" } ?: ""), onBack = session::back) {
        if (next != null) CarButton("Nächste Folge", main = true, big = true, onClick = session::next)
        CarButton("Fertig", main = next == null, big = true, onClick = session::back)
    }
}

@Composable
private fun LockedPage(session: Session, info: Info) = CalmPage(
    "Während der Fahrt gesperrt",
    when {
        info.mayRelease -> "Das Auto steht. Du kannst die Sperre jetzt aufheben."
        info.signal -> "Sobald das Auto einige Sekunden steht, kannst du die Sperre aufheben."
        else -> "Zurzeit kommt kein GPS-Signal. Ohne Signal bleibt es gesperrt."
    },
) { CarButton("Sperre aufheben", main = true, big = true, enabled = info.mayRelease) { session.unlock() } }
