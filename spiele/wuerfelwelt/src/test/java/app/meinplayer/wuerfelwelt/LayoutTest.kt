package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.Key
import app.meinplayer.spiel.RadioCorner
import app.meinplayer.spiel.Rect4
import app.meinplayer.spiel.next
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Auf jedem Bildschirm ist jeder Knopf gross genug, ganz zu sehen und liegt auf keinem anderen. */
class LayoutTest {
    private fun hits(a: Rect4, b: Rect4) = a.x < b.right - .5f && b.x < a.right - .5f && a.y < b.bottom - .5f && b.y < a.bottom - .5f
    private fun check(w: Float, h: Float, tv: Boolean, p: Play) {
        val l = p.layout; val all = l.boxes(p).toList(); val at = "${w}x$h ${p.page} Menü ${p.menu} Plan ${p.plan?.id} Blatt ${p.sheet}"
        // Und mit dem Steuerkreuz kommt man von überall überall hin.
        val spots = p.spots(); if (!p.menu) for (start in listOf(spots.first(), spots.last())) { val seen = hashSetOf(start.id); val open = ArrayDeque(seen); while (open.isNotEmpty()) { val o = open.removeFirst(); for (k in Key.entries) if (k != Key.OK) spots.next(o, k).let { if (seen.add(it)) open += it } }; assertEquals(at, emptySet<Id>(), spots.map { it.id }.toSet() - seen) }
        for ((id, r) in all) { assertTrue("$at $id $r ist zu klein", r.w >= 63.5f && r.h >= 63.5f); assertTrue("$at $id $r ragt hinaus", r.x >= 0 && r.y >= 0 && r.right <= w + .5f && r.bottom <= h + .5f) }
        for (i in all.indices) for (j in 0 until i) assertTrue("$at ${all[i]} ${all[j]}", !hits(all[i].second, all[j].second))
        // Wo das Radio steht, liegt nichts anderes: auf allen Seiten ausser der Nacht, und auch beim Bauen. Nur auf dem kleinsten Handy fehlt es dort.
        val radio = l.radio?.takeIf { p.quiet }?.box(h, p.slim); if (radio != null) for ((id, r) in all) assertTrue("$at $id liegt auf dem Radio", !hits(r, radio))
        if (l.radio == null) assertEquals(at, p.menu || p.page == Page.HELLO, p.quiet) else if (p.page == Page.NIGHT) assertFalse(at, p.quiet) else if (!p.large && p.sheet == null) assertEquals("$at Radio", p.menu || w >= 720 || l.tall || p.page != Page.WORLD && p.page != Page.SHOP, p.quiet)
        if (radio != null) assertTrue(at, radio.x >= 0 && radio.y >= 0 && radio.bottom <= h)
        if (p.page == Page.WORLD && !p.menu && p.sheet == null && !p.large) for ((id, r) in all) if (id.key != Btn.MODEL) assertTrue("$at $id liegt auf der freien Fläche ${l.free}", !hits(r, l.free)).also { if (radio != null) assertTrue("$at Radio auf der freien Fläche ${l.free}", !hits(radio, l.free)) }
        l.sign(p)?.let { r -> for ((id, o) in all) assertTrue("$at $id liegt auf der Zurück-Taste", !hits(o, r)); assertTrue(at, r.x >= 0 && r.right <= w && r.bottom <= h); if (radio != null) assertTrue("$at Radio auf der Zurück-Taste", !hits(radio, r)) }; if (tv && p.page == Page.WORLD && !p.menu && p.sheet == null && !p.large && w == 960f) assertTrue(at, l.sign(p) != null)
        if (p.page == Page.WORLD) assertTrue("$at frei ${l.free}", l.free.w >= 300 && l.free.h >= 230)
        // Der Streifen um die Schaufel ist nur auf kleinen Bildschirmen da und nimmt der Insel fast nichts weg.
        val brim = l.brim(l.boxes(p)); assertEquals(at, !tv && minOf(w, h) < 480 && Id(Btn.SHOVEL) in l.boxes(p), brim != null); if (brim != null) assertTrue("$at Streifen $brim, frei ${l.free}", l.free.bottom - brim.y <= 8 && brim.w * brim.h < w * h * .04f)
        // Vom Radio kommt nur etwas, wo es auch steht, und beim Bauen nie mitten aus der Welt.
        if (p.keys && p.page == Page.WORLD && !p.menu && p.sheet == null && !p.large && p.focus.key == Btn.CELL) for (k in Key.entries) assertFalse(at, p.edge(k))
    }
    /** Halbe Bildschirme und schwebende Fenster: Es wird eng, aber alles ist da, nichts liegt übereinander, und jeder Knopf bleibt zu treffen. */
    @Test fun everyPageInASmallWindow() {
        for ((w, h) in listOf(266f to 360f, 395f to 360f, 411f to 400f, 480f to 360f, 411f to 280f, 300f to 290f, 640f to 300f, 360f to 480f, 360f to 560f)) for (radio in listOf(null, RadioCorner(false, false), RadioCorner(false, true))) {
            val c = Child(FakeShelf(FULL), w = w, h = h, radio = radio); val p = c.p; val l = p.layout
            fun c() { val at = "${w}x$h ${p.page} Menü ${p.menu} Plan ${p.plan?.id} Schicht ${p.layer} Blatt ${p.sheet} Radio $radio"; val all = l.boxes(p).toList(); assertTrue(at, all.isNotEmpty()); val rest = if (p.page == Page.SHOP) listOf(Id(Btn.POT) to l.pot) else emptyList(); val r = radio?.takeIf { p.quiet }?.box(h, p.slim)
                for ((id, b) in all + rest) { assertTrue("$at $id $b ist zu klein", b.w >= 47.9f && b.h >= 47.9f); assertTrue("$at $id $b ragt hinaus", b.x >= -.1f && b.y >= -.1f && b.right <= w + .5f && b.bottom <= h + .5f); if (r != null) assertTrue("$at $id $b liegt auf dem Radio", !hits(b, r)) }
                for (i in all.indices) for (j in 0 until i) assertTrue("$at ${all[i]} ${all[j]}", !hits(all[i].second, all[j].second))
                if (p.page == Page.SHOP) for ((id, b) in all) assertTrue("$at $id $b neben dem Topf ${l.pot}", id.key == Btn.DROP || !hits(b, l.pot)); if (p.page == Page.WORLD) { assertTrue("$at frei ${l.free}", l.free.w >= 180 && l.free.h >= 90); p.sheet?.let { q -> val s = l.sheet(q.ask.need); assertTrue("$at $s", s.x >= 0 && s.y >= 0); for ((id, b) in all) if (id.key != Btn.PLACES) assertTrue("$at $id auf dem Blatt", !hits(b, s)) } } }
            fun go(k: Btn, n: Int = 0) { val i = Id(k, n); var turns = 0; while (k == Btn.CARD && i !in l.boxes(p) && turns++ < 9) { p.press(Id(Btn.NEXT)); c.wait(); c() }; assertTrue("${w}x$h $i fehlt auf ${p.page}", i in l.boxes(p)); p.press(i); c.wait() }
            c(); go(Btn.START); c(); repeat(2) { go(Btn.DRAWER); c() }; go(Btn.MOON); c(); go(Btn.ISLES); c(); go(Btn.NEW); c(); go(Btn.LAND, 0); go(Btn.SHOP); c(); go(Btn.HOME)
            for ((i, q) in PLANS.withIndex()) { go(Btn.MOON); go(Btn.ISLES); if (p.s.isles.size == SPACE) go(Btn.AWAY); c(); go(Btn.NEW); go(Btn.LAND, 0); go(Btn.PLANS); c(); go(Btn.CARD, i); assertEquals(q.id, p.plan?.id); c.wait(INTRO + 60); c(); go(Btn.MODEL); c(); go(Btn.MODEL); c() }
            go(Btn.LEAVE); go(Btn.MOON); go(Btn.FINISH); c(); val late = Child(FakeShelf(FULL), w = w, h = h, over = true, radio = radio).p; assertTrue(l.boxes(late).values.all { it.x >= 0 && it.y >= 0 && it.right <= w && it.bottom <= h })
            // Jedes Rechenblatt, auch das grösste.
            for (q in PLANS) for (a in q.asks) { val s = l.sheet(a.need); assertTrue("${w}x$h ${q.id} $s", s.x >= 0 && s.y >= 0 && s.right <= w && s.bottom <= h - 48) }
        }
    }
    @Test fun everyPageOnEveryScreen() {
        for ((w, h, tv) in listOf(Triple(960f, 600f, false), Triple(1280f, 800f, false), Triple(960f, 540f, true), Triple(800f, 360f, false), Triple(740f, 360f, false), Triple(915f, 412f, false), Triple(841f, 701f, false), Triple(701f, 841f, false), Triple(852f, 883f, false), Triple(883f, 852f, false), Triple(800f, 1280f, false), Triple(600f, 960f, false), Triple(390f, 844f, false), Triple(360f, 740f, false), Triple(640f, 360f, false), Triple(667f, 375f, false))) for (radio in listOf(null, RadioCorner(tv, false), RadioCorner(tv, true))) {
            val c = Child(FakeShelf(FULL), tv, w, h, radio = radio); val p = c.p
            fun c() = check(w, h, tv, p)
            fun go(k: Btn, n: Int = 0) { p.press(Id(k, n)); c.wait() }
            c(); go(Btn.START); c(); repeat(2) { go(Btn.DRAWER); c() }; go(Btn.MOON); c(); go(Btn.ISLES); c(); go(Btn.NEW); c(); go(Btn.LAND, 0); go(Btn.SHOP); c(); go(Btn.HOME); go(Btn.PLANS); c(); go(Btn.NEXT); c()
            for ((i, q) in PLANS.withIndex()) { go(Btn.MOON); go(Btn.ISLES); if (p.s.isles.size == SPACE) go(Btn.AWAY); c(); go(Btn.NEW); go(Btn.LAND, 0); go(Btn.PLANS); go(Btn.CARD, i); assertEquals(q.id, p.plan?.id); c(); c.wait(INTRO + 60); c(); if (p.sheet != null) { go(Btn.MUMPEL); c() }; go(Btn.MODEL); c(); go(Btn.MODEL); go(Btn.LEAVE) }
            assertTrue("Alle Pläne waren dran", p.s.isles.size + p.s.away.size >= 3 + PLANS.size); go(Btn.MOON); go(Btn.FINISH); c(); val late = Child(FakeShelf(FULL), tv, w, h, over = true, radio = radio); check(w, h, tv, late.p)
        }
    }
}
