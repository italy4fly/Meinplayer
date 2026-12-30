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
    /** Wie aufwendig das Glas gezeichnet wird. Was ein Gerät einmal nicht geschafft hat, wird bis zum nächsten Start nicht wieder versucht. */
    internal var look = Look.FULL; private set
    private val recent = FloatArray(WINDOW)
    private val sorted = FloatArray(WINDOW)
    private var counted = 0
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
        if (!active) counted = 0
        active = true
    }

    /** Ein Bild weiter. @param beat wie lange ein Bild auf diesem Bildschirm mindestens steht, in Sekunden; gefragt wird nur, wenn es darauf ankommt */
    internal fun step(passed: Float, beat: () -> Float = { 1f / 120 }) {
        // Kommt das Gerät nicht nach, gehört seine Kraft dem Fernsehbild. Ein einzelner Stocker gehört zum Wechsel des Bildschirms.
        slow = if (passed > 0.15f) slow + 1 else 0
        if (slow >= 3) {
            Log.w("MeinPlayer", "Glas beim Klappen ruht: Das Gerät ist zu langsam")
            tiredUntil = SystemClock.uptimeMillis() + 60_000
            slow = 0; shown = angle; strength = 0f; active = false
            return
        }
        measure(passed, beat)
        val seconds = passed.coerceAtMost(0.05f)
        val still = SystemClock.uptimeMillis() - movedAt > 450
        shown += (angle - shown) * (1f - exp(-seconds / 0.045f))
        val goal = if (still) 0f else 1f
        strength += (goal - strength) * (1f - exp(-seconds / (if (still) 0.16f else 0.05f)))
        if (still && strength < 0.01f) { strength = 0f; shown = angle; active = false }
    }

    /** Der mittlere der letzten Werte entscheidet: Ein einzelner Stocker zählt so nicht, und der lange beim Wechsel des Bildschirms gar nicht erst. */
    private fun measure(passed: Float, beat: () -> Float) {
        if (look == Look.CLEAR || passed > 0.15f) return
        recent[counted++ % WINDOW] = passed
        if (counted < WINDOW) return
        recent.copyInto(sorted); sorted.sort()
        val median = (sorted[WINDOW / 2 - 1] + sorted[WINDOW / 2]) / 2
        // Zeigt der Bildschirm nur sechzig Bilder je Sekunde, sind siebzehn Millisekunden kein Zeichen von Schwäche.
        if (median <= (if (look == Look.FULL) 0.014f else 0.028f) || median <= beat() * 1.25f) return
        look = if (look == Look.FULL) Look.LIGHT else Look.CLEAR
        counted = 0
        Log.i("MeinPlayer", "Glas beim Klappen jetzt ${look.label}: ${(median * 1000).toInt()} ms je Bild")
    }

    /** Nur Tests: wie nach einem Neustart. */
    internal fun fresh() { rest(); look = Look.FULL }

    internal fun rest() { counted = 0; angle = Float.NaN; strength = 0f; active = false; slow = 0; tiredUntil = 0 }

    override fun onSensorChanged(event: SensorEvent) = turn(event.values[0])
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

private const val WINDOW = 12

internal enum class Look(val label: String) { FULL("voll"), LIGHT("leicht"), CLEAR("ohne Unschärfe") }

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
float2 behind(float2 p, float gap) {
    float k = eye / (eye - gap);
    float2 middle = size * 0.5;
    return sideways > 0.5
        ? float2(hinge + (p.x - hinge) * cos(tilt) * k, middle.y + (p.y - middle.y) * k)
        : float2(middle.x + (p.x - middle.x) * k, hinge + (p.y - hinge) * cos(tilt) * k);
}
half4 darker(half4 c, float gap) { return half4(c.rgb * half(1.0 - shade * (1.0 - exp(-gap / (eye * 0.09)))), c.a); }
half4 look(float2 at) { return content.eval(clamp(at, float2(0.5), size - 0.5)); }
"""

private const val SMEAR = """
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

private const val THROUGH = HEAD + SMEAR + """
half4 main(float2 p) {
    float gap = gapAt(p);
    return smear(behind(p, gap), float2(1.0, 0.0), gap * haze, grain(p));
}
"""

private const val ACROSS = HEAD + SMEAR + """
half4 main(float2 p) {
    float gap = gapAt(p);
    return darker(smear(p, float2(0.0, 1.0), gap * haze, grain(p.yx + 17.0)), gap);
}
"""

/** Für Geräte, die nicht nachkommen: ein Durchgang, sieben Proben auf einer Scheibe, in jedem Punkt anders gedreht. Körniger, aber immer noch Milchglas. */
internal const val LIGHT = HEAD + """
half4 main(float2 p) {
    float gap = gapAt(p);
    float2 at = behind(p, gap);
    float reach = gap * haze;
    if (reach < 0.75) { return darker(look(at), gap); }
    float turn = grain(p) * 6.2832;
    half4 sum = half4(0.0);
    float all = 0.0;
    for (int i = 0; i < 7; i++) {
        float r = sqrt((float(i) + 0.5) / 7.0);
        float a = turn + float(i) * 2.39996;
        float w = exp(-3.0 * r * r);
        sum += look(at + float2(cos(a), sin(a)) * r * reach) * half(w);
        all += w;
    }
    return darker(sum / half(all), gap);
}
"""

/** Das Mindeste: gekippt und dunkler, aber scharf. */
internal const val CLEAR = HEAD + """
half4 main(float2 p) {
    float gap = gapAt(p);
    return darker(look(behind(p, gap)), gap);
}
"""

/** @param at Abstand des Scharniers vom linken oder oberen Rand, in Pixeln  @param sideways es läuft von oben nach unten  @param tilt Neigung des Glases im Bogenmass */
internal class Pane(var at: Float = 0f, var sideways: Boolean = true, var tilt: Float = 0f)

/**
 * Wo das Scharnier liegt. Aufgeklappt läuft es mitten durchs Fenster, zugeklappt liegt es am Rücken: beim Aussenbildschirm links.
 * @param turned wie das Gerät gedreht ist, [Surface.ROTATION_0] und so weiter
 * @param into wird wiederverwendet, damit nicht für jedes Bild ein neues Objekt entsteht
 */
internal fun pane(size: Size, inside: Boolean, turned: Int, angle: Float, strength: Float, into: Pane = Pane()): Pane {
    val upright = turned == Surface.ROTATION_0 || turned == Surface.ROTATION_180
    val along = if (upright) size.width else size.height
    val at = when {
        inside -> along / 2
        turned == Surface.ROTATION_0 || turned == Surface.ROTATION_270 -> 0f
        else -> along
    }
    val bent = ((if (inside) 180f - angle else angle) / 2).coerceIn(0f, 55f)
    return into.also { it.at = at; it.sideways = upright; it.tilt = Math.toRadians((bent * strength).toDouble()).toFloat() }
}

/** Ein Shader und was schon darin steht: Während des Klappens ändert sich nur die Neigung. */
@RequiresApi(33)
private class Layer(code: String) {
    private val shader = RuntimeShader(code)
    private var size = Size.Unspecified
    private var at = Float.NaN
    private var sideways = false
    private var density = 0f

    fun effect(size: Size, pane: Pane, density: Float): RenderEffect {
        if (this.size != size || at != pane.at || sideways != pane.sideways || this.density != density) {
            this.size = size; at = pane.at; sideways = pane.sideways; this.density = density
            shader.setFloatUniform("size", size.width, size.height)
            shader.setFloatUniform("hinge", at)
            shader.setFloatUniform("sideways", if (sideways) 1f else 0f)
            // So weit weg hält man das Handy: gut 32 Zentimeter.
            shader.setFloatUniform("eye", 2_000 * density)
            shader.setFloatUniform("haze", 0.17f)
            shader.setFloatUniform("shade", 0.55f)
        }
        shader.setFloatUniform("tilt", pane.tilt)
        // Der Effekt merkt sich die Werte von jetzt, darum braucht jedes Bild einen neuen.
        return RenderEffect.createRuntimeShaderEffect(shader, "content")
    }
}

@RequiresApi(33)
internal class Panes {
    private val through = Layer(THROUGH)
    private val across = Layer(ACROSS)
    // Die meisten Geräte brauchen diese beiden nie.
    private val light by lazy(LazyThreadSafetyMode.NONE) { Layer(LIGHT) }
    private val clear by lazy(LazyThreadSafetyMode.NONE) { Layer(CLEAR) }

    fun effect(size: Size, pane: Pane, density: Float, look: Look): androidx.compose.ui.graphics.RenderEffect = when (look) {
        Look.FULL -> RenderEffect.createChainEffect(across.effect(size, pane, density), through.effect(size, pane, density))
        Look.LIGHT -> light.effect(size, pane, density)
        Look.CLEAR -> clear.effect(size, pane, density)
    }.asComposeRenderEffect()
}

/** Legt das Glas über die ganze App. Auf Geräten ohne Scharnier bleibt [content] unberührt. */
@Composable
fun BehindFoldGlass(inPip: Boolean, content: @Composable () -> Unit) = WithHinge { Glazed(inPip, content) }

@Composable
private fun Glazed(inPip: Boolean, content: @Composable () -> Unit) {
    val activity = LocalActivity.current
    if (!BuildConfig.HINGE || Build.VERSION.SDK_INT < 33 || activity == null) return content()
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
    val view = LocalView.current
    LaunchedEffect(FoldGlass.active) {
        if (!FoldGlass.active) return@LaunchedEffect
        var before = 0L
        // Beides einmal für alle Bilder angelegt statt für jedes.
        val beat = { 1f / (view.display?.refreshRate?.takeIf { it > 1f } ?: 120f) }
        val frame = { now: Long ->
            if (before != 0L) FoldGlass.step((now - before) / 1e9f, beat)
            before = now
        }
        while (FoldGlass.active) withFrameNanos(frame)
    }
    val panes = androidx.compose.runtime.remember { runCatching { Panes() }.onFailure { Log.w("MeinPlayer", "Glas beim Klappen geht hier nicht", it) }.getOrNull() }
    val posture = rememberPosture()
    val pane = androidx.compose.runtime.remember { Pane() }
    Box(Modifier.fillMaxSize().graphicsLayer {
        // Neben einer anderen App oder als kleines Bild liegt das Scharnier irgendwo, nur nicht hier.
        if (panes == null || !FoldGlass.active || inPip || activity.isInMultiWindowMode) return@graphicsLayer
        pane(size, posture.wide, view.display?.rotation ?: Surface.ROTATION_0, FoldGlass.shown, FoldGlass.strength, pane)
        if (pane.tilt > 0.004f && size.minDimension > 1f) { renderEffect = panes.effect(size, pane, density, FoldGlass.look); clip = true }
    }) { content() }
}
