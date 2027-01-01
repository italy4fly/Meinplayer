package app.meinplayer.ui

import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonColors
import android.view.ViewConfiguration
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition.PRIMITIVE_CLICK
import android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK
import android.os.VibrationEffect.Composition.PRIMITIVE_TICK
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import app.meinplayer.graph
import kotlinx.coroutines.launch

private class Beat(val kind: Int, val strength: Float, val after: Int = 0)

/**
 * Was die Finger verstehen sollen. Wichtige Tasten der Fernbedienung fühlen sich verschieden an, damit man im Dunkeln nicht hinsehen muss.
 * [beats] braucht einen guten Vibrationsmotor, etwa den des Pixel 4. Sonst nimmt Android den nächstbesten eigenen Impuls.
 */
enum class Feel(private vararg val beats: Beat) {
    /** Eine Taste geht hinunter und kommt wieder hoch. */
    KEY(Beat(PRIMITIVE_CLICK, 0.6f)), RELEASE(Beat(PRIMITIVE_TICK, 0.3f)),
    /** Die große Taste in der Mitte. */
    MAIN(Beat(PRIMITIVE_CLICK, 1f)),
    /** Anschwellend für lauter, abklingend für leiser. */
    UP(Beat(PRIMITIVE_LOW_TICK, 0.5f), Beat(PRIMITIVE_CLICK, 0.8f, 40)), DOWN(Beat(PRIMITIVE_CLICK, 0.8f), Beat(PRIMITIVE_LOW_TICK, 0.5f, 40)),
    POWER(Beat(PRIMITIVE_CLICK, 1f), Beat(PRIMITIVE_CLICK, 1f, 90)),
    /** Der kleine Höcker auf der 5: Von ihm aus findet man alle Ziffern. */
    NOTCH(Beat(PRIMITIVE_CLICK, 0.6f), Beat(PRIMITIVE_TICK, 0.8f, 55)),
    /** Antippen von Karten, Knöpfen und Zeilen. */
    SOFT(Beat(PRIMITIVE_TICK, 0.5f)),
    /** Rasterung beim Halten, Schieben und Ziehen. */
    STEP(Beat(PRIMITIVE_LOW_TICK, 0.4f)),
    /** Der Tropfen rastet ein. */
    SNAP(Beat(PRIMITIVE_TICK, 0.7f)),
    ON(Beat(PRIMITIVE_LOW_TICK, 0.4f), Beat(PRIMITIVE_TICK, 0.9f, 45)), OFF(Beat(PRIMITIVE_TICK, 0.7f), Beat(PRIMITIVE_LOW_TICK, 0.3f, 45)),
    DONE(Beat(PRIMITIVE_TICK, 0.6f), Beat(PRIMITIVE_CLICK, 0.9f, 80)), NO(Beat(PRIMITIVE_CLICK, 0.9f), Beat(PRIMITIVE_CLICK, 0.9f, 60), Beat(PRIMITIVE_CLICK, 0.9f, 60));

    @RequiresApi(33)
    internal fun play(vibrator: Vibrator): Boolean {
        if (!vibrator.areAllPrimitivesSupported(PRIMITIVE_CLICK, PRIMITIVE_TICK, PRIMITIVE_LOW_TICK)) return false
        val effect = VibrationEffect.startComposition().apply { beats.forEach { addPrimitive(it.kind, it.strength, it.after) } }.compose()
        // Als Berührung gekennzeichnet: Wer die Vibration beim Tippen in Android abschaltet, spürt auch hier nichts.
        vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        return true
    }

    internal val constant: Int get() {
        val sdk = Build.VERSION.SDK_INT
        return when (this) {
            KEY, MAIN, UP, DOWN, NOTCH -> HapticFeedbackConstants.VIRTUAL_KEY
            RELEASE -> if (sdk >= 27) HapticFeedbackConstants.VIRTUAL_KEY_RELEASE else HapticFeedbackConstants.CLOCK_TICK
            POWER -> HapticFeedbackConstants.LONG_PRESS
            SOFT -> HapticFeedbackConstants.KEYBOARD_TAP
            STEP -> if (sdk >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK
            SNAP -> if (sdk >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
            ON -> if (sdk >= 34) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.VIRTUAL_KEY
            OFF -> if (sdk >= 34) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.CLOCK_TICK
            DONE -> if (sdk >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
            NO -> if (sdk >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        }
    }
}

class Touch(private val view: View) {
    operator fun invoke(feel: Feel) {
        val context = view.context
        if (!context.graph.user.data.value.settings.haptics) return
        try {
            if (Build.VERSION.SDK_INT >= 33 && context.getSystemService(Vibrator::class.java)?.let(feel::play) == true) return
        } catch (_: RuntimeException) {
            // Manche Hersteller versprechen Impulse, die ihr Motor nicht kennt. Dann eben der einfache.
        }
        view.performHapticFeedback(feel.constant)
    }
}

@Composable
fun rememberTouch(): Touch { val view = LocalView.current; return remember(view) { Touch(view) } }

/**
 * Gilt für alles Antippbare: die Welle von Material und dazu ein feiner Impuls beim Loslassen. Wer nur vorbeiwischt, spürt nichts.
 * @param holds langes Drücken öffnet etwas anderes. Dann hat Android sich beim Halten schon gemeldet.
 */
data class TouchIndication(private val holds: Boolean = false) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = TouchNode(interactionSource, holds)
}

private class TouchNode(private val source: InteractionSource, private val holds: Boolean) : DelegatingNode(), CompositionLocalConsumerModifierNode {
    init { delegate(ripple().create(source)) }

    override fun onAttach() {
        coroutineScope.launch {
            var since = SystemClock.uptimeMillis()
            source.interactions.collect {
                if (it is PressInteraction.Press) since = SystemClock.uptimeMillis()
                else if (it is PressInteraction.Release && (!holds || SystemClock.uptimeMillis() - since < ViewConfiguration.getLongPressTimeout())) Touch(currentValueOf(LocalView))(Feel.SOFT)
            }
        }
    }
}

/** Eine Zeile mit Schalter: Ein fühlt sich anders an als Aus. */
@Composable
fun Modifier.switchable(on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit): Modifier {
    val touch = rememberTouch()
    // Erst schalten: Wer die Vibration selbst abschaltet, soll nichts mehr spüren, beim Einschalten aber gleich.
    return toggleable(on, remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, ripple(), enabled, Role.Switch) { onChange(it); touch(if (it) Feel.ON else Feel.OFF) }
}

// Die Knöpfe von Material kennen nur ihre eigene Welle. Unter gleichem Namen, damit keiner vergessen geht.

@Composable
private fun felt(feel: Feel, onClick: () -> Unit): () -> Unit { val touch = rememberTouch(); return { touch(feel); onClick() } }

@Composable
fun Button(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = ButtonDefaults.shape, colors: ButtonColors? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit,
) = androidx.compose.material3.Button(
    // Ohne eigene Farbe trägt er den Akzent. Weiss ist nur der eine Knopf auf der Bühne und der Titelseite, alle anderen sind aus Glas.
    felt(Feel.KEY, onClick), modifier, enabled, shape, colors ?: ButtonDefaults.buttonColors(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, Glass, MaterialTheme.colorScheme.onSurfaceVariant),
    border = if (colors != null) BorderStroke(1.dp, Rim) else null, contentPadding = contentPadding, content = content,
)

@Composable
fun FilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(GlassStrong, Color.White), content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.FilledTonalButton(felt(Feel.KEY, onClick), modifier, enabled, colors = colors, border = BorderStroke(1.dp, Rim), content = content)

@Composable
fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.OutlinedButton(felt(Feel.KEY, onClick), modifier, enabled, colors = ButtonDefaults.outlinedButtonColors(Glass, MaterialTheme.colorScheme.onSurface), border = BorderStroke(1.dp, Rim), content = content)

@Composable
fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.TextButton(
        felt(Feel.SOFT, onClick), modifier, enabled, content = content,
        colors = if (app.meinplayer.V4) ButtonDefaults.textButtonColors(contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurface) else ButtonDefaults.textButtonColors(),
    )

@Composable
fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, feel: Feel = Feel.SOFT, content: @Composable () -> Unit) =
    androidx.compose.material3.IconButton(felt(feel, onClick), modifier, enabled, content = content)

@Composable
fun FilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, shape: Shape, colors: SelectableChipColors) =
    androidx.compose.material3.FilterChip(selected, felt(Feel.SNAP, onClick), label, modifier, shape = shape, colors = colors, border = BorderStroke(1.dp, if (selected) Rim else SolidColor(Hairline)))

@Composable
fun FilledIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    androidx.compose.material3.FilledIconButton(felt(Feel.KEY, onClick), modifier, colors = IconButtonDefaults.filledIconButtonColors(mainFill, onMain), content = content)

@Composable
fun FilledTonalIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, colors: IconButtonColors = IconButtonDefaults.filledTonalIconButtonColors(), content: @Composable () -> Unit) =
    androidx.compose.material3.FilledTonalIconButton(felt(Feel.KEY, onClick), modifier, colors = colors, content = content)
