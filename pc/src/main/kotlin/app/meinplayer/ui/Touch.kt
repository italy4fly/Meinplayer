package app.meinplayer.ui

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role

// Ein PC vibriert nicht. Damit die gemeinsamen Seiten trotzdem dieselben Namen benutzen können, steht hier dasselbe ohne Impulse.

enum class Feel { KEY, SOFT, STEP, SNAP, ON, OFF, DONE, NO }

object Touch { operator fun invoke(@Suppress("UNUSED_PARAMETER") feel: Feel) = Unit }

@Composable
fun rememberTouch(): Touch = Touch

@Suppress("FunctionName", "UNUSED_PARAMETER")
fun TouchIndication(holds: Boolean = false): IndicationNodeFactory = ripple()

@Composable
fun Modifier.switchable(on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit): Modifier = toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange)

@Composable
fun Button(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = ButtonDefaults.shape, colors: ButtonColors = ButtonDefaults.buttonColors(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit,
) = androidx.compose.material3.Button(onClick, modifier, enabled, shape, colors, contentPadding = contentPadding, content = content)

@Composable
fun FilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(), content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.FilledTonalButton(onClick, modifier, enabled, colors = colors, content = content)

@Composable
fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.OutlinedButton(onClick, modifier, enabled, content = content)

@Composable
fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.TextButton(onClick, modifier, enabled, content = content)

@Composable
fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, @Suppress("UNUSED_PARAMETER") feel: Feel = Feel.SOFT, content: @Composable () -> Unit) =
    androidx.compose.material3.IconButton(onClick, modifier, enabled, content = content)

@Composable
fun FilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, shape: Shape, colors: SelectableChipColors) =
    androidx.compose.material3.FilterChip(selected, onClick, label, modifier, shape = shape, colors = colors)

@Composable
fun FilledIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    androidx.compose.material3.FilledIconButton(onClick, modifier, content = content)

@Composable
fun FilledTonalIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, colors: IconButtonColors = IconButtonDefaults.filledTonalIconButtonColors(), content: @Composable () -> Unit) =
    androidx.compose.material3.FilledTonalIconButton(onClick, modifier, colors = colors, content = content)
