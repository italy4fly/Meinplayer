package app.meinplayer.wuerfelwelt

import android.content.Context
import app.meinplayer.spiel.Cupboard
import app.meinplayer.spiel.Flags
import app.meinplayer.spiel.NOTHING_YET
import app.meinplayer.spiel.SaveKind
import app.meinplayer.spiel.count
import app.meinplayer.spiel.listing

enum class Page { HELLO, WORLD, SHOP, PLANS, ISLES, NIGHT }
/** Wie weit der Anfang ist: Treppe für den Wolli, Funkelstein, frei, und danach auch der Hinweis auf die Pläne. */
enum class Lead { STAIR, SPARK, FREE, DONE }

/** So viele Inseln hat das Kind höchstens, und so viele weggelegte werden aufgehoben. Die Kiste ist gross: Wäre sie je voll, gäbe es keine neue Insel mehr. */
const val SPACE = 8
const val CRATE = 60
/** So viele Würfel eines Materials passen ins Regal, und so viele Schritte zurück überleben einen Neustart. */
const val SHELF = 20
const val KEPT = 12

/** [site] ist der Bauplatz, der zuletzt offen war. Auf den Plätzen in [waiting] steht auch schon etwas, dort geht es später weiter. */
data class Isle(val id: Int, val land: Land, val world: Cubes = land.fresh, val site: Site? = null, val waiting: List<Site> = emptyList())

/**
 * Alles, was bleibt.
 * @param open die Nummer der offenen Insel
 * @param hand das Material in der Hand, null ist die Schaufel
 * @param stock der Vorrat; was hier fehlt, kennt das Kind noch nicht
 * @param done die fertigen Pläne
 * @param undo je Insel die letzten Schritte, der neuste zuletzt
 * @param busy am offenen Plan der Insel wird gerade gebaut; sonst wartet er
 * @param way den Weg zum Regal mit der Fernbedienung ist dieses Kind schon gegangen
 */
data class State(val isles: List<Isle> = listOf(Isle(1, Land.MEADOW)), val away: List<Isle> = emptyList(), val open: Int = 1, val page: Page = Page.HELLO, val view: View = View(), val hand: Block? = Block.RED, val night: Boolean = false, val lead: Lead = Lead.STAIR,
    val stock: Map<Block, Int> = Mix.START.associateWith { 10 }, val done: Set<String> = emptySet(), val undo: Map<Int, List<Edit>> = emptyMap(), val busy: Boolean = false, val way: Boolean = false) {
    val isle get() = isles.firstOrNull { it.id == open } ?: isles[0]
}

private const val HEAD = "wuerfelwelt"

/** Je Zeile eine Sache, damit eine beschädigte Zeile höchstens sich selbst kostet. */
fun write(s: State) = buildString {
    append(HEAD).append(" 1\nseite:${s.page},${s.open}${if (s.busy) ",plan" else ""}\nblick:${s.view.rot},${s.view.zoom},${s.view.x},${s.view.y}\nhand:${s.hand?.key ?: '-'}\nnacht:${s.night}\nanfang:${s.lead}")
    if (s.way) append("\nregal:true"); append("\nvorrat:").append(s.stock.entries.joinToString(",") { "${it.key.key}${it.value}" }); append("\nfertig:").append(s.done.joinToString(","))
    fun site(q: Site) = q.run { append("$plan,$x,$y,$z,$rot,$asked") }
    fun isle(kind: String, i: Isle) { append("\n$kind:${i.id}|${i.land}|"); i.site?.let(::site); for (q in i.waiting) { append("\nwarte:${i.id}|"); site(q) }; for (z in 0 until SIDE) append("\nlage:${i.id}|$z|").append(i.world.layer(z)) }
    for (i in s.isles) isle("insel", i); for (i in s.away) isle("kiste", i)
    for ((id, steps) in s.undo) if (steps.isNotEmpty()) append("\nzurueck:$id|").append(steps.takeLast(KEPT).joinToString(" ") { "${it.cell}${it.old.key}${it.new.key}${if (it.paid) 1 else 0}" })
}

/** Liest, was lesbar ist. Eine fremde oder leere Datei ergibt null, eine aus einer neueren Fassung nicht. */
fun read(text: String): State? {
    val lines = text.split('\n').map { it.trim() }
    if (!lines[0].startsWith("$HEAD ") || lines[0].removePrefix("$HEAD ").trim().toIntOrNull() == null) return null
    fun all(kind: String) = lines.mapNotNull { l -> l.removePrefix("$kind:").takeIf { it != l } }
    fun one(kind: String) = all(kind).firstOrNull().orEmpty()
    val layers = HashMap<Int, HashMap<Int, String>>(); for (l in all("lage")) { val q = l.split('|', limit = 3); val id = q[0].toIntOrNull() ?: continue; val z = q.getOrNull(1)?.toIntOrNull()?.takeIf { it in 0 until SIDE } ?: continue; layers.getOrPut(id) { HashMap() }.putIfAbsent(z, q.getOrNull(2) ?: continue) }
    val waits = all("warte").mapNotNull { l -> val id = l.substringBefore('|').toIntOrNull() ?: return@mapNotNull null; site(l.substringAfter('|', ""))?.let { id to it } }.groupBy({ it.first }, { it.second })
    fun isles(kind: String) = all(kind).mapNotNull { l -> val q = l.split('|'); val id = q[0].toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null; val land = Land.entries.firstOrNull { it.name == q.getOrNull(1) } ?: Land.MEADOW; val site = q.getOrNull(2)?.let(::site)
        Isle(id, land, Cubes.of(layers[id] ?: emptyMap(), land), site, waits[id].orEmpty().filter { it.plan != site?.plan }.distinctBy { it.plan }) }.distinctBy { it.id }
    val isles = isles("insel").take(SPACE).ifEmpty { listOf(Isle(1, Land.MEADOW)) }; val away = isles("kiste").filter { a -> isles.none { it.id == a.id } }.takeLast(CRATE)
    val page = one("seite").split(','); val v = one("blick").split(',')
    fun near(i: Int) = v.getOrNull(i)?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(0f, 15f) ?: 7.5f
    val stock = LinkedHashMap<Block, Int>(); for (b in Mix.START) stock[b] = 10; for (e in one("vorrat").split(',')) { val b = e.firstOrNull()?.let { Block.of(it) }?.takeIf { it.mine } ?: continue; stock[b] = e.drop(1).toIntOrNull()?.coerceIn(1, SHELF) ?: continue }
    val undo = HashMap<Int, List<Edit>>(); for (l in all("zurueck")) { val id = l.substringBefore('|').toIntOrNull() ?: continue; val isle = isles.firstOrNull { it.id == id } ?: continue; steps(l.substringAfter('|', ""), isle.world).takeIf { it.isNotEmpty() }?.let { undo[id] = it } }
    val open = page.getOrNull(1)?.toIntOrNull()?.takeIf { o -> isles.any { it.id == o } } ?: isles[0].id
    return State(isles, away, open, Page.entries.firstOrNull { it.name == page[0] } ?: Page.HELLO,
        View(v[0].toIntOrNull()?.and(3) ?: 0, Zoom.entries.firstOrNull { it.name == v.getOrNull(1) } ?: Zoom.NEAR, near(2), near(3)),
        // Ohne lesbare Zeile und bei etwas Unbekanntem liegt die Schaufel in der Hand; die kennt jedes Kind.
        one("hand").firstOrNull()?.let { Block.of(it) }?.takeIf { it in stock }, one("nacht") == "true", Lead.entries.firstOrNull { it.name == one("anfang") } ?: Lead.DONE,
        stock, one("fertig").split(',').filterTo(LinkedHashSet()) { plan(it) != null }, undo, page.getOrNull(2) == "plan" && isles.first { it.id == open }.site != null, one("regal") == "true")
}
private fun site(text: String): Site? { val q = text.split(','); val p = plan(q[0]) ?: return null; val n = q.drop(1).map { it.toIntOrNull() ?: return null }; if (n.size != 5) return null
    return Site(p.id, n[0], n[1], n[2], n[3], n[4]).takeIf { it.rot in 0..3 && it.x in 0..SIDE - p.wide && it.y in 0..SIDE - p.deep && it.z - p.ground >= 0 && it.z >= 1 && it.z + p.high - p.ground <= SIDE } }
/** Nur Schritte, die sich vom jetzigen Stand aus wirklich zurücknehmen lassen. */
private fun steps(text: String, world: Cubes): List<Edit> { val out = ArrayDeque<Edit>(); var w = world
    for (e in text.split(' ').asReversed()) { val n = e.takeWhile { it.isDigit() }; val rest = e.drop(n.length); val cell = n.toIntOrNull()?.takeIf { it < CELLS } ?: break; if (rest.length != 3) break; val old = Block.of(rest[0]) ?: break; val new = Block.of(rest[1]) ?: break
        if (w[cell] != new || new == Block.SEA || new == Block.BED || out.size == KEPT) break; val s = Edit(cell, old, new, rest[2] == '1'); out.addFirst(s); w = w.with(s.back()) }
    return out.toList() }

/** Die Inseln mit ihren Plänen, der Vorrat und was fertig ist; nicht, wohin das Kind schaut, was es in der Hand hat und wie weit der Anfang ist. */
object CubeSaves : SaveKind {
    override val form = 1
    private val fresh by lazy { State().bare() }
    /** Welcher Plan gerade offen liegt, ist nur ein Blättern: Alle angefangenen zählen gleich. */
    private fun Isle.bare() = copy(site = null, waiting = (listOfNotNull(site) + waiting).sortedBy { it.plan })
    private fun State.bare() = write(State(isles.map { it.bare() }, away.map { it.bare() }, stock = stock.toSortedMap(), done = done.toSortedSet()))
    override fun core(text: String) = read(text)?.bare()?.let { if (it == fresh) "" else it }
    override fun line(text: String) = read(text)?.run {
        val changed = isles.sumOf { i -> val was = i.land.fresh; (0 until CELLS).count { was[it] != i.world[it] } }
        // Eine Insel hat jedes Kind; erst was darauf anders ist, sagt etwas über den Stand.
        listing(count(isles.size, "Insel", "Inseln").takeIf { isles.size > 1 || changed > 0 }, count(changed, "Würfel verändert", "Würfel verändert"), count(done.size, "Plan fertig", "Pläne fertig"))
    } ?: NOTHING_YET
}

interface Shelf : Flags { fun load(): State?; fun save(state: State) }

/** Der Spielstand auf diesem Gerät. */
class Store(context: Context, file: String = "wuerfelwelt.txt", prefs: String = "wuerfelwelt") : Cupboard<State>(context, file, prefs, ::read, ::write), Shelf
