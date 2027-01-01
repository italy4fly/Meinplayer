package app.meinplayer.heldenkino

import app.meinplayer.spiel.RadioCorner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Auf jedem Gerät hat alles Platz, ist gross genug für kleine Finger, und nichts liegt übereinander. */
class PlanTest {
    private val screens = listOf("Tablet" to (960f to 600f), "Fernseher" to (960f to 540f), "gross" to (1280f to 800f), "Handy" to (800f to 360f), "kleines Handy" to (640f to 360f), "langes Handy" to (915f to 412f), "Fold offen" to (841f to 701f), "hochkant" to (800f to 1280f), "hochkant klein" to (600f to 960f), "Fold hochkant" to (701f to 841f), "Fold fast quadratisch" to (852f to 883f), "Fold gedreht" to (883f to 852f))

    @Test fun everyButtonFitsEverywhere() {
        val worlds = listOf(World(HEROES, FILMS), World(), World(List(14) { random(Hero.blank(it + 1), 3) }, List(9) { FILMS[it % 2].copy(id = it + 1) }))
        for ((name, size) in screens) for (radio in listOf(null, false, true)) for (world in worlds) for (page in Page.entries) for (area in Area.entries.takeIf { page == Page.WORKSHOP } ?: listOf(Area.BODY)) for (tab in Tab.entries.takeIf { page == Page.COMIC } ?: listOf(Tab.PLACE)) for (hero in listOf(1, 4)) {
            val tv = name == "Fernseher"; val plan = Plan(size.first, size.second, tv, radio?.let { RadioCorner(tv, it) }); val p = Play(FakeShelf(State(world, Desk(page, hero, 2, 1, area, tab))), FakeEars(), false, page.name, tv); p.low = plan.low
            check("$name $page $area $tab", p, plan, tv)
            if (p.page == Page.FOYER) { p.press(Id(Btn.MOON)); check("$name Menü", p, plan, tv) }
            if (p.page == Page.POSTER) { p.press(Id(Btn.WATCH)); p.pause(); check("$name Pause", p, plan, tv) }
        }
    }
    private fun check(what: String, p: Play, plan: Plan, tv: Boolean, least: Float = 63.5f) {
        val boxes = plan.boxes(p); assertEquals("$what: Rahmen und Knöpfe sind dieselben", p.spots().map { it.id }.toSet(), boxes.keys)
        // Wo das Radio steht, liegt nichts anderes, auch nicht mit dem Senderknopf daneben.
        plan.radio?.takeIf { p.quiet }?.box(plan.h, plan.slim(p))?.let { r -> for ((id, b) in boxes) assertTrue("$what $id $b unter dem Radio $r", b.x >= r.right || b.y >= r.bottom || b.bottom <= r.y || b.right <= r.x) }
        for ((id, b) in boxes) {
            assertTrue("$what $id ragt hinaus: $b", b.x >= -.1f && b.y >= -.1f && b.right <= plan.w + .1f && b.bottom <= plan.h + .1f)
            if (tv) assertTrue("$what $id liegt im Rand, den Fernseher abschneiden: $b", b.x >= 38 && b.right <= plan.w - 38 && b.y >= 20 && b.bottom <= plan.h - 20)
            // Über das Malblatt fährt der Finger hinweg, dort darf ein Feld kleiner sein.
            if (id.key != Btn.CELL) assertTrue("$what $id ist zu klein: $b", b.w >= (if (id.key == Btn.COLOR && least < 63.5f) 35f else if (id.key == Btn.COLOR && plan.w < 700 && plan.low) 56f else least) && b.h >= least) else assertTrue("$what $id: $b", b.w >= if (least < 63.5f) 22 else 40)
        }
        val list = boxes.entries.toList()
        for (i in list.indices) for (j in 0 until i) { val a = list[i].value; val b = list[j].value; val x = minOf(a.right, b.right) - maxOf(a.x, b.x); val y = minOf(a.bottom, b.bottom) - maxOf(a.y, b.y); assertTrue("$what: ${list[i].key} und ${list[j].key} überdecken sich", x < .6f || y < .6f) }
    }

    /** Fenster neben einem anderen Programm. Kleiner darf dort alles sein, aber alles ist da, liegt frei und lässt sich treffen. */
    @Test fun everyButtonFitsInASmallWindow() {
        val worlds = listOf(World(HEROES, FILMS), World(), World(List(14) { random(Hero.blank(it + 1), 3) }, List(9) { FILMS[it % 2].copy(id = it + 1) }))
        for (size in listOf(480f to 600f, 600f to 640f, 480f to 360f, 360f to 500f, 360f to 700f, 375f to 712f, 411f to 560f, 411f to 700f, 440f to 700f)) for (radio in listOf(null, false, true)) for (world in worlds) for (page in Page.entries) for (area in Area.entries.takeIf { page == Page.WORKSHOP } ?: listOf(Area.BODY)) for (tab in Tab.entries.takeIf { page == Page.COMIC } ?: listOf(Tab.PLACE)) for (hero in listOf(1, 4)) {
            val plan = Plan(size.first, size.second, false, radio?.let { RadioCorner(false, it) }); val p = Play(FakeShelf(State(world, Desk(page, hero, 2, 1, area, tab))), FakeEars(), false, page.name); p.low = plan.flat; val what = "${size.first} x ${size.second} $page $area $tab"
            check(what, p, plan, false, 44f); if (p.page == Page.COMIC) assertTrue("$what: ${plan.view}", plan.view.w >= 100 && plan.view.h >= 48 && plan.boxes(p)[Id(Btn.ACTION)]!!.w >= 63.5f)
            if (p.page == Page.FOYER) { p.press(Id(Btn.MOON)); check("$what Menü", p, plan, false, 44f) }
            if (p.page == Page.POSTER) { p.press(Id(Btn.WATCH)); p.pause(); check("$what Pause", p, plan, false, 44f) }
        }
    }
}
