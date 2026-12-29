package app.meinplayer.ui

import android.animation.ValueAnimator
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.meinplayer.BuildConfig
import kotlin.math.abs
import kotlin.math.exp

/**
 * Beim Klappen wirkt das Handy durchsichtig: Der Inhalt bleibt im Raum stehen, und die Bildschirmhälften drehen sich wie
 * Milchglas davor. Am Scharnier berührt das Glas den Inhalt, dort ist er scharf. Je weiter das Glas absteht, desto
 * verschwommener und dunkler wird es. Geführt vom Winkel des Scharniers, nicht von einer Uhr.
 *
 * Bleibt das Handy halb offen stehen, klärt sich das Glas: Wer es aufstellt, will schauen.
 */
object FoldGlass : SensorEventListener {
    /** Winkel laut Sensor: 0 zu, 180 offen. */
    private var angle = Float.NaN
    private var movedAt = 0L
    private var slow = 0
    private var tiredUntil = 0L
    /** Was gerade zu sehen ist; läuft der Hand weich nach. */
    internal var shown by mutableFloatStateOf(Float.NaN); private set
    internal var strength by mutableFloatStateOf(0f); private set
    /** Das Glas ist in Bewegung oder klärt sich noch. */
    var active by mutableStateOf(false); private set

    /** Neuer Winkel vom Sensor. */
    fun turn(to: Float) {
        if (to.isNaN() || to !in 0f..360f) return
        // Der erste Wert sagt nur, wie das Handy daliegt. Und ein Zittern der Hand ist noch kein Klappen.
        if (angle.isNaN()) { angle = to; shown = to; return }
        // Halb offen hingestellt federt das Scharnier bei jedem Tippen etwas nach: Aus der Ruhe braucht es deshalb mehr.
        if (abs(to - angle) < if (active) 1.5f else 5f) return
        angle = to
        if (SystemClock.uptimeMillis() < tiredUntil) { shown = to; return }
        movedAt = SystemClock.uptimeMillis()
        active = true
    }

    /** Ein Bild weiter. */
    internal fun step(passed: Float) {
        // Kommt das Gerät nicht nach, gehört seine Kraft dem Fernsehbild. Ein einzelner Stocker gehört zum Wechsel des Bildschirms.
        slow = if (passed > 0.15f) slow + 1 else 0
        if (slow >= 3) {
            Log.w("MeinPlayer", "Glas beim Klappen ruht: Das Gerät ist zu langsam")
            tiredUntil = SystemClock.uptimeMillis() + 60_000
            slow = 0; shown = angle; strength = 0f; active = false
            return
        }
        val seconds = passed.coerceAtMost(0.05f)
        val still = SystemClock.uptimeMillis() - movedAt > 450
        shown += (angle - shown) * (1f - exp(-seconds / 0.045f))
        val goal = if (still) 0f else 1f
        strength += (goal - strength) * (1f - exp(-seconds / (if (still) 0.16f else 0.05f)))
        if (still && strength < 0.01f) { strength = 0f; shown = angle; active = false }
    }

    internal fun rest() { angle = Float.NaN; strength = 0f; active = false; slow = 0; tiredUntil = 0 }

    override fun onSensorChanged(event: SensorEvent) = turn(event.values[0])
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

/** Der Weg eines Lichtstrahls: vom Auge durch den Punkt auf dem gekippten Glas bis zum Inhalt dahinter. */
private const val HEAD = """
uniform shader content;
uniform float2 size;
uniform float hinge;
uniform float sideways;
uniform float tilt;
uniform float eye;
uniform float haze;
uniform float shade;
float gapAt(float2 p) { return abs((sideways > 0.5 ? p.x : p.y) - hinge) * sin(tilt); }
float grain(float2 p) { return fract(sin(dot(fract(p * 0.0137), float2(12.9898, 78.233))) * 4375.8547) - 0.5; }
half4 look(float2 at) { return content.eval(clamp(at, float2(0.5), size - 0.5)); }
half4 smear(float2 at, float2 way, float reach, float jitter) {
    if (reach < 0.75) { return look(at); }
    half4 sum = half4(0.0);
    float all = 0.0;
    for (int i = -7; i <= 7; i++) {
        float t = (float(i) + jitter) / 7.0;
        float w = exp(-3.0 * t * t);
        sum += look(at + way * t * reach) * half(w);
        all += w;
    }
    return sum / half(all);
}
"""

private const val THROUGH = HEAD + """
half4 main(float2 p) {
    float gap = gapAt(p);
    float k = eye / (eye - gap);
    float2 middle = size * 0.5;
    float2 at = sideways > 0.5
        ? float2(hinge + (p.x - hinge) * cos(tilt) * k, middle.y + (p.y - middle.y) * k)
        : float2(middle.x + (p.x - middle.x) * k, hinge + (p.y - hinge) * cos(tilt) * k);
    return smear(at, float2(1.0, 0.0), gap * haze, grain(p));
}
"""

private const val ACROSS = HEAD + """
half4 main(float2 p) {
    float gap = gapAt(p);
    half4 c = smear(p, float2(0.0, 1.0), gap * haze, grain(p.yx + 17.0));
    float dark = 1.0 - shade * (1.0 - exp(-gap / (eye * 0.09)));
    return half4(c.rgb * half(dark), c.a);
}
"""

/** @param at Abstand des Scharniers vom linken oder oberen Rand, in Pixeln  @param sideways es läuft von oben nach unten  @param tilt Neigung des Glases im Bogenmass */
internal class Pane(val at: Float, val sideways: Boolean, val tilt: Float)

/**
 * Wo das Scharnier liegt. Aufgeklappt läuft es mitten durchs Fenster, zugeklappt liegt es am Rücken: beim Aussenbildschirm links.
 * @param turned wie das Gerät gedreht ist, [Surface.ROTATION_0] und so weiter
 */
internal fun pane(size: Size, inside: Boolean, turned: Int, angle: Float, strength: Float): Pane {
    val upright = turned == Surface.ROTATION_0 || turned == Surface.ROTATION_180
    val along = if (upright) size.width else size.height
    val at = when {
        inside -> along / 2
        turned == Surface.ROTATION_0 || turned == Surface.ROTATION_270 -> 0f
        else -> along
    }
    val bent = ((if (inside) 180f - angle else angle) / 2).coerceIn(0f, 55f)
    return Pane(at, upright, Math.toRadians((bent * strength).toDouble()).toFloat())
}

@RequiresApi(33)
private class Panes {
    private val through = RuntimeShader(THROUGH)
    private val across = RuntimeShader(ACROSS)

    fun effect(size: Size, pane: Pane, density: Density): androidx.compose.ui.graphics.RenderEffect {
        for (s in listOf(through, across)) {
            s.setFloatUniform("size", size.width, size.height)
            s.setFloatUniform("hinge", pane.at)
            s.setFloatUniform("sideways", if (pane.sideways) 1f else 0f)
            s.setFloatUniform("tilt", pane.tilt)
            // So weit weg hält man das Handy: gut 32 Zentimeter.
            s.setFloatUniform("eye", with(density) { 2_000.dp.toPx() })
            s.setFloatUniform("haze", 0.17f)
            s.setFloatUniform("shade", 0.55f)
        }
        return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(across, "content"), RenderEffect.createRuntimeShaderEffect(through, "content")).asComposeRenderEffect()
    }
}

/** Legt das Glas über die ganze App. Auf Geräten ohne Scharnier bleibt [content] unberührt. */
@Composable
fun BehindFoldGlass(inPip: Boolean, content: @Composable () -> Unit) {
    val activity = LocalActivity.current
    if (!BuildConfig.FOLD || Build.VERSION.SDK_INT < 33 || activity == null) return content()
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val sensors = activity.getSystemService(SensorManager::class.java)
        val hinge = sensors.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)
        val power = activity.getSystemService(PowerManager::class.java)
        var stopped = 0L
        val watch = LifecycleEventObserver { _, e ->
            // Nach einer Pause ist die Lage neu: Was in der Tasche geklappt wurde, wird nicht nachgespielt.
            if (e == Lifecycle.Event.ON_START && stopped > 0 && SystemClock.elapsedRealtime() - stopped > 2_000) FoldGlass.rest()
            // Wer Animationen abgeschaltet hat oder Strom spart, bekommt keine.
            if (e == Lifecycle.Event.ON_START && hinge != null && ValueAnimator.areAnimatorsEnabled() && !power.isPowerSaveMode) sensors.registerListener(FoldGlass, hinge, SensorManager.SENSOR_DELAY_GAME)
            // Der Winkel bleibt gemerkt: Beim Wechsel des Bildschirms hält Android die App manchmal kurz an, das Klappen geht aber weiter.
            if (e == Lifecycle.Event.ON_STOP) { stopped = SystemClock.elapsedRealtime(); sensors.unregisterListener(FoldGlass) }
        }
        owner.lifecycle.addObserver(watch)
        onDispose { owner.lifecycle.removeObserver(watch); sensors.unregisterListener(FoldGlass); FoldGlass.rest() }
    }
    LaunchedEffect(FoldGlass.active) {
        var before = 0L
        while (FoldGlass.active) withFrameNanos { now ->
            if (before != 0L) FoldGlass.step((now - before) / 1e9f)
            before = now
        }
    }
    val view = LocalView.current
    val panes = androidx.compose.runtime.remember { runCatching { Panes() }.onFailure { Log.w("MeinPlayer", "Glas beim Klappen geht hier nicht", it) }.getOrNull() }
    val posture = rememberPosture()
    Box(Modifier.fillMaxSize().graphicsLayer {
        // Neben einer anderen App oder als kleines Bild liegt das Scharnier irgendwo, nur nicht hier.
        if (panes == null || !FoldGlass.active || inPip || activity.isInMultiWindowMode) return@graphicsLayer
        val pane = pane(size, posture.wide, view.display?.rotation ?: Surface.ROTATION_0, FoldGlass.shown, FoldGlass.strength)
        if (pane.tilt > 0.004f && size.minDimension > 1f) { renderEffect = panes.effect(size, pane, this); clip = true }
    }) { content() }
}
