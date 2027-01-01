package app.meinplayer.tv

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.view.KeyEvent
import android.view.View
import app.meinplayer.showCovers
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wie viel malt die Seite? Gezählt werden bemalte Bildschirmflächen: 1 heisst, der ganze Bildschirm wurde einmal bemalt.
 * Das ist nicht die Box. Sie behält eigene Ebenen und malt nur neu, was sich ändert; ein Vergleich zwischen zwei Ständen taugt trotzdem. Version 4.8 hatte 7.4 in Ruhe, beim Blättern 15.8 im Mittel und höchstens 17.3.
 */
class TvPaintTest : TvRobot() {
    /** Malt wirklich und zählt dabei mit. */
    private class Counter(private val page: Bitmap) : Canvas(page) {
        var full = 0.0; var layers = 0.0; var wide = 0
        private val whole = page.width.toDouble() * page.height
        private val clip = Rect(); private val at = Matrix(); private val box = RectF()
        fun start() { full = 0.0; layers = 0.0; wide = 0 }
        private fun area(l: Float, t: Float, r: Float, b: Float): Double {
            if (!getClipBounds(clip)) return 0.0
            box.set(maxOf(l, clip.left.toFloat()), maxOf(t, clip.top.toFloat()), minOf(r, clip.right.toFloat()), minOf(b, clip.bottom.toFloat()))
            if (box.width() <= 0 || box.height() <= 0) return 0.0
            @Suppress("DEPRECATION") getMatrix(at); at.mapRect(box); return box.width().toDouble() * box.height() / whole
        }
        private fun paint(l: Float, t: Float, r: Float, b: Float, p: Paint?) {
            if (p != null && p.alpha == 0) return
            val a = if (p?.style == Paint.Style.STROKE) area(l, t, r, b) * (2.0 * p.strokeWidth * ((r - l) + (b - t)) / ((r - l) * (b - t)).coerceAtLeast(1f)).coerceAtMost(1.0) else area(l, t, r, b)
            full += a; if (a > 0.4) wide++
        }
        override fun drawRect(l: Float, t: Float, r: Float, b: Float, p: Paint) { paint(l, t, r, b, p); super.drawRect(l, t, r, b, p) }
        override fun drawRect(r: RectF, p: Paint) { paint(r.left, r.top, r.right, r.bottom, p); super.drawRect(r, p) }
        override fun drawRect(r: Rect, p: Paint) { paint(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat(), p); super.drawRect(r, p) }
        override fun drawRoundRect(l: Float, t: Float, r: Float, b: Float, x: Float, y: Float, p: Paint) { paint(l, t, r, b, p); super.drawRoundRect(l, t, r, b, x, y, p) }
        override fun drawPath(path: Path, p: Paint) { val r = RectF(); @Suppress("DEPRECATION") path.computeBounds(r, true); paint(r.left, r.top, r.right, r.bottom, p); super.drawPath(path, p) }
        override fun drawBitmap(b: Bitmap, src: Rect?, dst: Rect, p: Paint?) { paint(dst.left.toFloat(), dst.top.toFloat(), dst.right.toFloat(), dst.bottom.toFloat(), p); super.drawBitmap(b, src, dst, p) }
        override fun drawColor(c: Int) { if (c ushr 24 > 0) { full += area(-1e6f, -1e6f, 1e6f, 1e6f); wide++ }; super.drawColor(c) }
        private fun layer(l: Float, t: Float, r: Float, b: Float) { area(l, t, r, b).let { layers += it; full += it } }
        override fun saveLayer(l: Float, t: Float, r: Float, b: Float, p: Paint?): Int { layer(l, t, r, b); return super.saveLayer(l, t, r, b, p) }
        override fun saveLayer(r: RectF?, p: Paint?): Int { if (r == null) layer(-1e6f, -1e6f, 1e6f, 1e6f) else layer(r.left, r.top, r.right, r.bottom); return super.saveLayer(r, p) }
        override fun saveLayerAlpha(l: Float, t: Float, r: Float, b: Float, a: Int): Int { layer(l, t, r, b); return super.saveLayerAlpha(l, t, r, b, a) }
    }

    private val counter by lazy { Counter(Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)) }
    private fun paint(): Counter { ui.runOnUiThread { counter.start(); ui.activity.window.decorView.draw(counter) }; return counter }

    // Was der Faden der Oberfläche anfordert, zählt die Java-Maschine des Prüfrechners; Android kennt die Abfrage nicht.
    private val bean: Any = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)!!
    private val asked = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
    @Suppress("DEPRECATION") private fun allocated() = asked.invoke(bean, Thread.currentThread().id) as Long

    private class Ride(val most: Double, val mean: Double, val layers: Double, val bytes: Long)
    /** Blättert nach rechts oder mit [key] anderswohin, alle [every] Bilder ein Druck, und malt jedes Bild. */
    private fun ride(frames: Int, every: Int, key: Int = KeyEvent.KEYCODE_DPAD_RIGHT): Ride {
        ui.mainClock.autoAdvance = false; val all = mutableListOf<Double>(); var layers = 0.0; var bytes = 0L
        try {
            repeat(frames) { n ->
                if (n % every == 0) { send(key, KeyEvent.ACTION_DOWN); send(key, KeyEvent.ACTION_UP) }
                ui.runOnUiThread { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)); val was = allocated(); ui.mainClock.advanceTimeByFrame(); counter.start(); ui.activity.window.decorView.draw(counter); bytes += allocated() - was }
                all += counter.full; layers = maxOf(layers, counter.layers)
            }
        } finally { ui.mainClock.autoAdvance = true }
        return Ride(all.max(), all.average(), layers, bytes / frames)
    }

    @Test fun count() {
        server.showCovers(ui.activity); login(); until("Fokus") { focus().isNotEmpty() }; pause(1_500)
        fun say(s: String) = println("MALEN $s")
        paint().let { say("Start in Ruhe: %.2f Flächen, davon Ebenen %.2f, fast bildschirmgross %d".format(it.full, it.layers, it.wide)); assertTrue("Ruhe ${it.full}", it.full < 6.5) }
        down(); pause(1_500)
        paint().let { say("Start auf einem Film: %.2f Flächen, davon Ebenen %.2f, fast bildschirmgross %d".format(it.full, it.layers, it.wide)) }
        ride(10, 100) // warm
        ride(60, 10).let { say("Blättern schnell: höchstens %.2f, im Mittel %.2f, Ebenen höchstens %.2f, %d Byte je Bild".format(it.most, it.mean, it.layers, it.bytes)); assertTrue("Blättern ${it.mean} ${it.most} ${it.layers}", it.mean < 11 && it.most < 13 && it.layers < 3.4) }
        pause(1_500)
        ride(60, 60).let { say("Ein Schritt: höchstens %.2f, im Mittel %.2f, Ebenen höchstens %.2f, %d Byte je Bild".format(it.most, it.mean, it.layers, it.bytes)) }
    }

    /** Senderliste und Filmraster, von oben nach unten. Version 4.8 hatte im Mittel 3.8 und 4.6 Flächen, 4.9 hat 4.5 und 5.1. */
    @Test fun lists() {
        server.moreMovies = 60; server.showCovers(ui.activity); login(); until("Fokus") { focus().isNotEmpty() }
        val nav = androidx.lifecycle.ViewModelProvider(ui.activity)[app.meinplayer.ui.NavViewModel::class.java]; val got = mutableListOf<Double>()
        for (tab in listOf(app.meinplayer.ui.Tab.LIVE, app.meinplayer.ui.Tab.MOVIES)) {
            ui.runOnUiThread { nav.select(tab) }; until("$tab") { focus().length > 4 && focus().substringBefore(" ") != "Start" }; pause(1_500); ride(10, 100)
            ride(60, 10, KeyEvent.KEYCODE_DPAD_DOWN).let { println("MALEN $tab: höchstens %.2f, im Mittel %.2f, Ebenen höchstens %.2f, %d Byte je Bild".format(it.most, it.mean, it.layers, it.bytes)); got += it.mean }
        }
        assertTrue("$got", got[0] < 5.0 && got[1] < 5.6)
    }
}
