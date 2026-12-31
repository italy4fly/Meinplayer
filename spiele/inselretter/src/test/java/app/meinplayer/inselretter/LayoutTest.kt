package app.meinplayer.inselretter

import app.meinplayer.spiel.Key
import app.meinplayer.spiel.RadioCorner
import app.meinplayer.spiel.Rect4
import app.meinplayer.spiel.next
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Auf jedem Bildschirm ist jeder Knopf gross genug, ganz zu sehen und liegt auf keinem anderen. */
class LayoutTest {
    private fun hits(a: Rect4, b: Rect4) = a.x < b.right - .5f && b.x < a.right - .5f && a.y < b.bottom - .5f && b.y < a.bottom - .5f
    private fun check(w: Float, h: Float, tv: Boolean, p: Play, radio: RadioCorner?) {
        val l = Layout(w, h, tv, radio); p.layout = l; p.free = l.free(p); val all = l.boxes(p).toList(); val at = "${w}x$h ${p.page} ${p.mode}"
        // Und mit dem Steuerkreuz kommt man von überall überall hin.
        val spots = p.spots(); for (start in listOf(spots.first(), spots.last())) { val seen = hashSetOf(start.id); val open = ArrayDeque(seen); while (open.isNotEmpty()) { val o = open.removeFirst(); for (k in Key.entries) if (k != Key.OK) spots.next(o, k).let { if (seen.add(it)) open += it } }; assertEquals(at, emptySet<Id>(), spots.map { it.id }.toSet() - seen) }
        for ((id, r) in all) { assertTrue("$at $id $r ist zu klein", r.w >= 63.9f && r.h >= 63.9f); assertTrue("$at $id $r ragt hinaus", r.x >= 0 && r.y >= 0 && r.right <= w + .5f && r.bottom <= h + .5f) }
        // Wo das Radio steht, liegt nichts anderes, auch nicht mit dem Senderknopf daneben.
        radio?.takeIf { p.quiet }?.box(h, l.slim(p))?.let { r -> for ((id, b) in all) assertTrue("$at $id $b unter dem Radio $r", !hits(r, b)); if (p.page == Page.CARD || p.page == Page.BUILD) { val f = l.field(p.page); assertTrue("$at Insel unter dem Radio", !hits(r, Rect4(f.x, f.y, f.u * COLS, f.u * DEEP * ROWS))) } }
        if (p.page == Page.BUILD && !p.menu && radio != null) assertEquals("$at Radio beim Malen", !l.low, p.quiet)
        for (i in all.indices) for (j in 0 until i) assertTrue("$at ${all[i]} ${all[j]}", !hits(all[i].second, all[j].second))
        if (p.page == Page.MAP || p.page == Page.BUILD || p.page == Page.CARD) { val f = l.field(p.page); val map = Rect4(f.x, f.y, f.u * COLS, f.u * DEEP * ROWS); assertTrue("$at Felder ${f.u}", f.u >= 48); assertTrue(map.x >= 0 && map.right <= w && map.bottom <= h); for ((id, r) in all) assertTrue("$at $id liegt auf der Insel", !hits(r, map)) }
    }
    @Test fun everyPageOnEveryScreen() {
        for ((w, h, tv) in listOf(Triple(960f, 600f, false), Triple(1280f, 800f, false), Triple(960f, 540f, true), Triple(800f, 360f, false), Triple(740f, 360f, false), Triple(780f, 360f, false), Triple(841f, 701f, false), Triple(852f, 883f, false), Triple(883f, 852f, false), Triple(852f, 830f, false), Triple(852f, 1000f, false), Triple(701f, 841f, false), Triple(800f, 1280f, false), Triple(600f, 960f, false))) for (radio in listOf(null, RadioCorner(tv, false), RadioCorner(tv, true))) {
            val p = Play(FakeShelf(FULL), FakeEars(), false, tv = tv)
            fun c() = check(w, h, tv, p, radio)
            fun go(k: Btn, n: Int = 0) = p.press(Id(k, n))
            c(); go(Btn.START); c(); go(Btn.MOON); c(); go(Btn.GO_ON); go(Btn.SEA); c(); go(Btn.MISSION, 26); c(); go(Btn.CHECK); repeat(8) { go(Btn.ARROW) }; c(); go(Btn.GO); c(); p.back(); repeat(60) { p.step() }; p.back(); go(Btn.HOME)
            go(Btn.MISSION, 20); go(Btn.CHECK); repeat(10) { go(Btn.ARROW) }; c(); go(Btn.HOME); go(Btn.MISSION, 0); go(Btn.CHECK); repeat(2) { go(Btn.ARROW, Go.RIGHT.ordinal) }; go(Btn.GO); repeat(900) { p.step() }; c(); go(Btn.HOME); go(Btn.HOME); go(Btn.SHELF); c(); go(Btn.ISLE); c(); go(Btn.EDIT); c(); go(Btn.HOME); go(Btn.AWAY); c(); go(Btn.HOME); p.back(); go(Btn.FINISH); c()
        }
    }
}
