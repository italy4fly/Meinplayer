package app.meinplayer.ui

import android.app.ActivityManager
import android.content.Context
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme

/**
 * Am Rand bricht das Glas das Licht wie eine dicke Linse: Was darunter liegt, erscheint dort gestaucht und mit einem Hauch Farbsaum.
 * Zu helles wird gedämpft. So bleibt weiße Schrift lesbar, auch wenn gerade ein weißes Plakat unter der Leiste durchläuft.
 */
private const val LENS = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float depth;
uniform float brightest;

float outside(float2 p) {
    float2 q = abs(p) - size * 0.5 + radius;
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - radius;
}

half4 main(float2 at) {
    float2 p = at - size * 0.5;
    float inside = -outside(p);
    float2 bend = float2(0.0);
    if (inside < depth) {
        float t = clamp(1.0 - inside / depth, 0.0, 1.0);
        float2 slope = float2(outside(p + float2(1.0, 0.0)) - outside(p - float2(1.0, 0.0)), outside(p + float2(0.0, 1.0)) - outside(p - float2(0.0, 1.0)));
        bend = -slope / max(length(slope), 0.001) * (1.0 - sqrt(1.0 - t * t)) * depth * 1.8;
    }
    float3 c = float3(content.eval(at + bend * 0.9).r, content.eval(at + bend).g, content.eval(at + bend * 1.1).b);
    float l = dot(c, float3(0.2126, 0.7152, 0.0722));
    c = clamp(mix(float3(l), c, 1.35), 0.0, 1.0);
    l = dot(c, float3(0.2126, 0.7152, 0.0722));
    return half4(half3(c * (brightest / max(l, brightest))), 1.0);
}
"""

/** Einmal versucht, dann gemerkt: Lehnt ein Grafiktreiber die Linse ab, gibt es schlichtes Milchglas. */
private object Lens {
    @Volatile private var broken = false

    fun possible(context: Context) = Build.VERSION.SDK_INT >= 33 && !broken && !context.getSystemService(ActivityManager::class.java).isLowRamDevice

    @RequiresApi(33)
    fun effect(size: Size, radius: Float, depth: Float, blur: Float): androidx.compose.ui.graphics.RenderEffect? = try {
        val shader = RuntimeShader(LENS).apply {
            setFloatUniform("size", size.width, size.height)
            setFloatUniform("radius", radius)
            setFloatUniform("depth", depth)
            setFloatUniform("brightest", 0.42f)
        }
        RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"), RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)).asComposeRenderEffect()
    } catch (_: RuntimeException) {
        broken = true
        null
    }
}

/**
 * Schwebendes Glas über der Seite. Ab Android 13 mit Linse, auf 12 als Milchglas.
 * Davor gibt es keinen Weichzeichner, dort ist es fast deckend: Text hinter Text könnte niemand lesen.
 */
@Composable
fun Modifier.glass(b: Backdrop, light: Color, corner: Dp): Modifier {
    val context = LocalContext.current
    val base = light.compositeOver(MaterialTheme.colorScheme.background)
    val tint = light.compositeOver(MaterialTheme.colorScheme.surfaceContainerLow)
    val density = LocalDensity.current
    val behind = rememberGraphicsLayer()
    var here by remember { mutableStateOf(Offset.Zero) }
    val shaped = clip(RoundedCornerShape(corner))
    if (!canBlur) return shaped.drawWithCache { onDrawBehind { drawRect(tint.copy(alpha = 0.97f)) } }
    return shaped.onGloballyPositioned { here = it.positionInRoot() }.drawWithCache {
        val lens = if (Build.VERSION.SDK_INT >= 33 && Lens.possible(context) && size.minDimension > 1f) with(density) {
            Lens.effect(size, corner.toPx().coerceAtMost(size.minDimension / 2), 18.dp.toPx().coerceAtMost(size.minDimension / 2), 9.dp.toPx())
        } else null
        val blur = with(density) { 28.dp.toPx() }
        behind.renderEffect = lens ?: BlurEffect(blur, blur, TileMode.Clamp)
        val veil = tint.copy(alpha = if (lens != null) 0.45f else 0.78f)
        val sheen = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.09f), 0.5f to Color.Transparent)
        onDrawBehind {
            behind.record { drawRect(base); translate(b.at.x - here.x, b.at.y - here.y) { drawLayer(b.layer) } }
            drawLayer(behind)
            drawRect(veil)
            drawRect(sheen)
        }
    }
}
