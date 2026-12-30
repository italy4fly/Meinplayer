package app.meinplayer.spielen

import android.content.Context
import android.graphics.Canvas
import android.graphics.LightingColorFilter
import app.meinplayer.heldenkino.Actor
import app.meinplayer.heldenkino.Hero
import app.meinplayer.heldenkino.Prop
import app.meinplayer.heldenkino.PropArt
import app.meinplayer.heldenkino.Puppet
import app.meinplayer.heldenkino.Wear
import app.meinplayer.heldenkino.favourite
import app.meinplayer.heldenkino.read
import app.meinplayer.klotzhafen.Guest
import app.meinplayer.klotzhafen.Move
import app.meinplayer.spiel.Sprite
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.sin
import app.meinplayer.inselretter.Guest as IsleGuest

/** Der Held, an dem im Heldenkino zuletzt gearbeitet wurde. Der fremde Spielstand wird hier nur gelesen. */
internal fun visitor(context: Context, save: String): Visitor? =
    try { File(context.filesDir, save).takeIf { it.exists() }?.readText()?.let(::read)?.favourite()?.let(::Visitor) } catch (_: IOException) { null }

/** Ein Held spaziert durch den Klotzhafen, mit denselben Wegen wie Kiro, und winkt auf der Heimatinsel den Rettern zu. */
internal class Visitor(private val hero: Hero) : Guest, IsleGuest {
    override val name = hero.called
    private val o = Actor()
    private var puppet: Puppet? = null
    private var umbrella: Sprite? = null
    // Am Abend wird er wie alles im Hafen etwas dunkler, bleibt aber gut zu sehen.
    private val dusk = Array(9) { i -> val k = 255 - i * 9; LightingColorFilter((k shl 16) or ((k + 2).coerceAtMost(255) shl 8) or 255, 0) }

    override fun draw(c: Canvas, s: Float, move: Move?, part: Float, time: Float, right: Boolean, sleeps: Boolean, calm: Boolean, dark: Float) {
        val size = s * 1.12f; val p = puppet?.takeIf { it.s == size } ?: Puppet(hero, size).also { puppet = it; umbrella = null }
        p.tint(if (dark <= 0f) null else dusk[(dark * 8).toInt().coerceIn(0, 8)])
        o.reset(0f, right); val beat = sin(time * .42f)
        when (move) {
            Move.RUN -> { o.stride = beat; o.armL = 14 + 26 * beat; o.armR = 14 - 26 * beat; o.tilt = 4f; o.wind = .7f }
            Move.CLIMB -> { o.stride = beat * .7f; o.armL = 140 + 24 * beat; o.armR = 140 - 24 * beat }
            Move.HOP -> { o.armL = 70f; o.armR = 70f; o.wind = .8f }
            // Hinunter geht es an einem Schirm, auch für Helden ohne Umhang.
            Move.GLIDE -> { o.armR = 165f; o.armL = 40f; o.wind = 1f; val q = umbrella ?: PropArt(size * .30f).prop(Prop.UMBRELLA, Wear.WHOLE).also { umbrella = it }; c.drawBitmap(q.bitmap, (if (right) 1 else -1) * size * .2f - q.x, -size * .72f - q.y, null) }
            null -> { o.sit = 1f; o.lids = sleeps }
        }
        c.save(); if (move == null) c.translate(0f, -size * .07f) else if (move == Move.RUN && !calm) c.translate(0f, -abs(beat) * s * .04f); p.draw(c, o, time, calm); c.restore()
    }

    /** Auf den Inseln steht er beim Steg. Winken und Schlafen genügen, unterwegs sind dort die anderen. */
    override fun draw(c: Canvas, size: Float, time: Float, waves: Boolean, sleeps: Boolean, calm: Boolean) {
        val p = puppet?.takeIf { it.s == size } ?: Puppet(hero, size).also { puppet = it; umbrella = null }
        o.reset(0f, true); o.lids = sleeps; if (sleeps) o.sit = 1f
        // Er winkt ab und zu, nicht ohne Pause.
        if (waves && time % 420 < 130) o.armR = 140f + if (calm) 0f else 18f * sin(time * .16f)
        p.draw(c, o, time * .5f, calm)
    }
}
