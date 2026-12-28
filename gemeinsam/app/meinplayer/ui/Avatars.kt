package app.meinplayer.ui

import app.meinplayer.ui.Face
import androidx.compose.foundation.lazy.rememberLazyListState
import app.meinplayer.Sideways
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.meinplayer.data.Look
import kotlin.random.Random

/** Ein Merkmal, an dem man drehen kann. */
enum class Part(val label: String, val options: List<String>, val get: (Look) -> Int, val set: (Look, Int) -> Look) {
    FIGURE("Figur", listOf("Mensch", "Katze", "Bär", "Fuchs", "Panda", "Hase"), { it.figure }, { l, i -> l.copy(figure = i) }),
    HAIR("Frisur", listOf("Kurz", "Scheitel", "Lang", "Locken", "Dutt", "Zöpfe", "Bob", "Glatze"), { it.hair }, { l, i -> l.copy(hair = i) }),
    HAIR_COLOR("Haarfarbe", listOf("Schwarz", "Dunkelbraun", "Braun", "Rot", "Blond", "Grau", "Blau"), { it.hairColor }, { l, i -> l.copy(hairColor = i) }),
    SKIN("Haut", listOf("Sehr hell", "Hell", "Mittel", "Oliv", "Braun", "Dunkel"), { it.skin }, { l, i -> l.copy(skin = i) }),
    FACE("Gesicht", listOf("Lächeln", "Lachen", "Zwinkern", "Gelassen"), { it.face }, { l, i -> l.copy(face = i) }),
    EXTRA("Extra", listOf("Nichts", "Brille", "Sonnenbrille", "Kopfhörer", "Mütze", "Bart"), { it.extra }, { l, i -> l.copy(extra = i) });

    companion object {
        /** Tiere brauchen weder Frisur noch Hautfarbe. */
        fun of(look: Look) = if (look.figure == 0) entries.toList() else listOf(FIGURE, FACE, EXTRA)
    }
}

internal fun Part.choices(look: Look) = if (this == Part.EXTRA && look.figure != 0) options.dropLast(1) else options
internal fun Part.next(look: Look) = set(look, (get(look) + 1) % choices(look).size)
/** Ein Bart am Hasen ist gespeichert vielleicht noch da, gezeichnet wird er nicht. */
internal fun Part.current(look: Look) = choices(look).getOrElse(get(look)) { choices(look).first() }

fun surprise(random: Random = Random.Default) = Look(
    if (random.nextInt(3) == 0) random.nextInt(1, 6) else 0, random.nextInt(6), random.nextInt(8), random.nextInt(7), random.nextInt(4), random.nextInt(5),
)

/** Zum Aussuchen: Jede Möglichkeit zeigt sich gleich am eigenen Gesicht. */
@Composable
fun LookPicker(look: Look, color: Color, modifier: Modifier = Modifier, onChange: (Look) -> Unit) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    var part by remember { mutableStateOf(Part.FIGURE) }
    val parts = Part.of(look)
    val shown = part.takeIf { it in parts } ?: Part.FIGURE
    val top = rememberLazyListState()
    Sideways(top) { LazyRow(state = top, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(parts, key = { _, p -> p }) { _, p -> FilterChip(p == shown, { part = p }, { Text(p.label) }, shape = CircleShape, colors = glassChip()) }
    } }
    val list = remember(shown) { LazyListState() }
    LaunchedEffect(shown) { shown.get(look).let { if (it > 2) list.scrollToItem(it - 1) } }
    Sideways(list) { LazyRow(state = list, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(shown.choices(look)) { i, name ->
            val on = shown.current(look) == name
            Column(
                Modifier.selectable(on, role = Role.RadioButton) { onChange(shown.set(look, i)) }.semantics(true) { contentDescription = name }, Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
            ) {
                Face(shown.set(look, i), color, Modifier.border(3.dp, if (on) Color.White else Color.Transparent, CircleShape).padding(5.dp).size(62.dp))
                Text(name, style = MaterialTheme.typography.labelMedium, color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    } }
}

// ---- Zeichnung ----

private val skins = listOf(0xFFFFE0CC, 0xFFF7C9A6, 0xFFE5AC82, 0xFFC98F62, 0xFF9C6644, 0xFF6B432E).map(::Color)
private val hairs = listOf(0xFF1E1B22, 0xFF40291E, 0xFF75492B, 0xFFB5502B, 0xFFE3B25A, 0xFFB9BEC8, 0xFF3F7FD6).map(::Color)
private val Ink = Color(0xFF22222C)
private val Shirt = Color(0xFF26314A)

/** Ein Gesicht auf einem Feld von 100 × 100. Augen und Mund sitzen bei allen Figuren gleich, darum passt jede Brille jedem. */
@Composable
fun Face(look: Look, color: Color, modifier: Modifier = Modifier) = Canvas(modifier.clip(CircleShape)) {
    drawRect(Brush.verticalGradient(listOf(lerp(color, Color.White, 0.28f), color)))
    val unit = size.minDimension / 100f
    scale(unit, unit, Offset.Zero) {
        if (look.figure == 0) person(look) else animal(look)
        extra(look)
    }
}

private fun DrawScope.oval(c: Color, x: Float, y: Float, rx: Float, ry: Float) = drawOval(c, Offset(x - rx, y - ry), Size(rx * 2, ry * 2))
private fun DrawScope.box(c: Color, l: Float, t: Float, r: Float, b: Float, round: Float) = drawRoundRect(c, Offset(l, t), Size(r - l, b - t), CornerRadius(round))
private fun DrawScope.line(c: Color, w: Float, draw: Path.() -> Unit) = drawPath(Path().apply(draw), c, style = Stroke(w, cap = StrokeCap.Round))
private fun DrawScope.fill(c: Color, draw: Path.() -> Unit) = drawPath(Path().apply(draw), c)

private fun DrawScope.person(look: Look) {
    val skin = skins.getOrElse(look.skin) { skins[1] }
    val dark = lerp(skin, Color(0xFF7A3B22), 0.22f)
    val hair = hairs.getOrElse(look.hairColor) { hairs[1] }
    // Was hinter dem Kopf liegt
    when (look.hair) {
        2 -> box(hair, 25f, 22f, 75f, 86f, 24f)
        3 -> for ((x, y, r) in listOf(Triple(29f, 40f, 13f), Triple(71f, 40f, 13f), Triple(33f, 27f, 13f), Triple(67f, 27f, 13f), Triple(50f, 20f, 15f), Triple(28f, 53f, 9f), Triple(72f, 53f, 9f))) oval(hair, x, y, r, r)
        4 -> oval(hair, 50f, 14f, 11f, 10f)
        5 -> { oval(hair, 22f, 60f, 8f, 15f); oval(hair, 78f, 60f, 8f, 15f); oval(Color(0xFFFF6B5E), 26f, 47f, 4.5f, 4f); oval(Color(0xFFFF6B5E), 74f, 47f, 4.5f, 4f) }
        6 -> box(hair, 25f, 20f, 75f, 65f, 21f)
    }
    // Schultern, Hals, Ohren, Kopf
    fill(Shirt) { moveTo(12f, 104f); cubicTo(14f, 82f, 32f, 79f, 50f, 79f); cubicTo(68f, 79f, 86f, 82f, 88f, 104f); close() }
    box(dark, 42f, 62f, 58f, 84f, 8f)
    oval(dark, 29.5f, 49f, 4.5f, 6f); oval(dark, 70.5f, 49f, 4.5f, 6f)
    fill(skin) { moveTo(30f, 42f); cubicTo(30f, 20f, 70f, 20f, 70f, 42f); cubicTo(70f, 62f, 62f, 73f, 50f, 73f); cubicTo(38f, 73f, 30f, 62f, 30f, 42f); close() }
    if (look.extra == 5) fill(lerp(hair, Color.Black, 0.08f)) {
        moveTo(30f, 46f); cubicTo(33f, 56f, 41f, 56f, 50f, 56f); cubicTo(59f, 56f, 67f, 56f, 70f, 46f); cubicTo(70f, 66f, 61f, 77f, 50f, 77f); cubicTo(39f, 77f, 30f, 66f, 30f, 46f); close()
    }
    oval(Color(0x26E0564A), 37f, 57f, 5f, 3.4f); oval(Color(0x26E0564A), 63f, 57f, 5f, 3.4f)
    // Haare vorn
    when (look.hair) {
        0 -> fill(hair) { moveTo(28f, 44f); cubicTo(26f, 14f, 74f, 12f, 72f, 44f); cubicTo(69f, 36f, 66f, 33f, 60f, 32f); cubicTo(52f, 35f, 42f, 34f, 37f, 32f); cubicTo(32f, 35f, 30f, 38f, 28f, 44f); close() }
        1 -> fill(hair) { moveTo(28f, 45f); cubicTo(22f, 16f, 60f, 10f, 68f, 22f); cubicTo(75f, 27f, 74f, 38f, 72f, 45f); cubicTo(69f, 37f, 62f, 32f, 58f, 25f); cubicTo(52f, 34f, 36f, 34f, 28f, 45f); close() }
        2, 4, 5 -> fill(hair) { moveTo(28f, 47f); cubicTo(24f, 14f, 76f, 14f, 72f, 47f); cubicTo(70f, 36f, 60f, 32f, 50f, 25f); cubicTo(40f, 32f, 30f, 36f, 28f, 47f); close() }
        3 -> for ((x, y, r) in listOf(Triple(35f, 29f, 8f), Triple(45f, 25f, 8f), Triple(56f, 25f, 8f), Triple(65f, 29f, 8f))) oval(hair, x, y, r, r)
        6 -> fill(hair) { moveTo(27f, 50f); cubicTo(23f, 13f, 77f, 13f, 73f, 50f); lineTo(69f, 38f); lineTo(31f, 38f); close() }
        else -> oval(Color.White.copy(alpha = 0.25f), 42f, 31f, 6f, 3f)
    }
    brows(if (look.hair == 7) lerp(dark, Ink, 0.5f) else lerp(hair, Ink, 0.35f))
    line(dark, 1.8f) { moveTo(50f, 50f); quadraticTo(52.5f, 55f, 49f, 55.5f) }
    eyes(look.face, Ink); mouth(look.face)
}

private fun DrawScope.brows(c: Color) {
    line(c, 2f) { moveTo(37.5f, 41.5f); quadraticTo(41.5f, 39f, 45.5f, 41f) }
    line(c, 2f) { moveTo(54.5f, 41f); quadraticTo(58.5f, 39f, 62.5f, 41.5f) }
}

private fun DrawScope.eyes(face: Int, c: Color) {
    when (face) {
        1 -> for (x in listOf(41.5f, 58.5f)) line(c, 2.3f) { moveTo(x - 3.5f, 49f); quadraticTo(x, 45f, x + 3.5f, 49f) }
        else -> {
            oval(c, 41.5f, 48f, 2.7f, 3.3f); oval(Color.White, 42.4f, 46.8f, 0.9f, 0.9f)
            if (face == 2) line(c, 2.3f) { moveTo(55f, 48.5f); quadraticTo(58.5f, 46f, 62f, 48.5f) }
            else { oval(c, 58.5f, 48f, 2.7f, 3.3f); oval(Color.White, 59.4f, 46.8f, 0.9f, 0.9f) }
        }
    }
}

private fun DrawScope.mouth(face: Int, c: Color = Color(0xFF8E3434)) = when (face) {
    1 -> { fill(c) { moveTo(42f, 60f); lineTo(58f, 60f); cubicTo(57f, 70f, 43f, 70f, 42f, 60f); close() }; box(Color.White, 43.5f, 60f, 56.5f, 62.5f, 1f) }
    3 -> line(c, 2.2f) { moveTo(45f, 63f); lineTo(55f, 62.5f) }
    else -> line(c, 2.3f) { moveTo(43f, 61f); quadraticTo(50f, 67f, 57f, 61f) }
}

private fun DrawScope.animal(look: Look) {
    val (fur, light, inner) = when (look.figure) {
        1 -> Triple(Color(0xFF8D94A8), Color(0xFFE9ECF4), Color(0xFFF2A9B8))
        2 -> Triple(Color(0xFF9A6A43), Color(0xFFE6C39B), Color(0xFFD9A273))
        3 -> Triple(Color(0xFFE77B37), Color(0xFFFFF3E6), Color(0xFF4A2A22))
        4 -> Triple(Color(0xFFF8F8FA), Color(0xFFFFFFFF), Color(0xFF2A2A33))
        else -> Triple(Color(0xFFEFE4DA), Color(0xFFFFFFFF), Color(0xFFF4B3C0))
    }
    val ears = if (look.figure == 4) Color(0xFF2A2A33) else fur
    fill(if (look.figure == 4) Color(0xFF2A2A33) else lerp(fur, Color.Black, 0.12f)) { moveTo(16f, 104f); cubicTo(18f, 82f, 34f, 78f, 50f, 78f); cubicTo(66f, 78f, 82f, 82f, 84f, 104f); close() }
    for (s in listOf(-1f, 1f)) {
        fun x(v: Float) = 50f + s * v
        when (look.figure) {
            1, 3 -> {
                fill(ears) { moveTo(x(26f), 44f); quadraticTo(x(29f), 20f, x(25f), 12f); quadraticTo(x(14f), 16f, x(6f), 28f); close() }
                fill(inner) { moveTo(x(22f), 34f); quadraticTo(x(24f), 24f, x(22f), 19f); quadraticTo(x(16f), 22f, x(12f), 29f); close() }
            }
            5 -> { oval(ears, x(12f), 18f, 8f, 21f); oval(inner, x(12f), 19f, 4f, 15f) }
            else -> { oval(ears, x(21f), 26f, 10f, 10f); if (look.figure == 2) oval(inner, x(21f), 27f, 5.5f, 5.5f) }
        }
    }
    oval(fur, 50f, 50f, 28f, 26f)
    if (look.figure == 3) for (s in listOf(-1f, 1f)) fill(light) { moveTo(50f + s * 27f, 53f); quadraticTo(50f + s * 14f, 50f, 50f, 60f); lineTo(50f, 76f); quadraticTo(50f + s * 22f, 74f, 50f + s * 27f, 53f); close() }
    else oval(light, 50f, 62f, 14f, 10.5f)
    if (look.figure == 4) { rotated(-1f); rotated(1f) }
    eyes(look.face, Ink)
    oval(if (look.figure == 1 || look.figure == 5) Color(0xFFE58A9B) else Ink, 50f, 56f, 3.6f, 2.5f)
    if (look.figure == 1 || look.figure == 5) for (s in listOf(-1f, 1f)) for (d in listOf(-2f, 2f)) line(Ink.copy(alpha = 0.35f), 1f) { moveTo(50f + s * 16f, 60f + d); lineTo(50f + s * 29f, 59f + d * 2) }
    mouth(look.face, Color(0xFF6B2F33))
}

/** Die dunklen Augenflecken des Pandas. */
private fun DrawScope.rotated(s: Float) { oval(Color(0xFF2A2A33), 50f + s * 9.5f, 49f, 7f, 8f); oval(Color.White.copy(alpha = 0.92f), 50f + s * 8.5f, 48f, 4.2f, 4.6f) }

private fun DrawScope.extra(look: Look) {
    when (look.extra) {
        1 -> {
            for (x in listOf(41f, 59f)) { oval(Color.White.copy(alpha = 0.22f), x, 48.5f, 7.5f, 7f); drawOval(Ink, Offset(x - 7.5f, 41.5f), Size(15f, 14f), style = Stroke(2f)) }
            line(Ink, 2f) { moveTo(48.5f, 47.5f); quadraticTo(50f, 46f, 51.5f, 47.5f) }
        }
        2 -> {
            for (x in listOf(33f, 51.5f)) { box(Color(0xFF15151B), x, 42f, x + 15.5f, 55f, 5f); line(Color.White.copy(alpha = 0.35f), 1.6f) { moveTo(x + 4f, 46f); lineTo(x + 7f, 44.5f) } }
            line(Color(0xFF15151B), 2.6f) { moveTo(30f, 44.5f); lineTo(70f, 44.5f) }
        }
        3 -> {
            line(Color(0xFFF5F6FA), 5f) { moveTo(25f, 48f); cubicTo(22f, 8f, 78f, 8f, 75f, 48f) }
            box(Color(0xFFF5F6FA), 19f, 42f, 29f, 60f, 5f); box(Color(0xFFF5F6FA), 71f, 42f, 81f, 60f, 5f)
            box(Color(0xFF3C4763), 26f, 44f, 31f, 58f, 2.5f); box(Color(0xFF3C4763), 69f, 44f, 74f, 58f, 2.5f)
        }
        4 -> {
            val wool = Color(0xFFD9463E)
            fill(wool) { moveTo(26f, 34f); cubicTo(26f, 6f, 74f, 6f, 74f, 34f); close() }
            box(lerp(wool, Color.White, 0.18f), 24f, 29f, 76f, 38f, 4.5f); oval(Color.White, 50f, 11f, 6f, 6f)
        }
    }
}
