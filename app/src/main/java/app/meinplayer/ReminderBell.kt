package app.meinplayer

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Program
import app.meinplayer.ui.AppIcon
import app.meinplayer.ui.Feel
import app.meinplayer.ui.Glass
import app.meinplayer.ui.clock
import app.meinplayer.ui.rememberPart
import app.meinplayer.ui.rememberTouch

/**
 * Die Glocke an einer Sendung, die noch kommt: Antippen erinnert, nochmal antippen lässt es bleiben.
 * @param wide als Knopf mit Text, wo Platz ist
 */
@Composable
fun ReminderBell(channel: LiveChannel, program: Program, modifier: Modifier = Modifier, wide: Boolean = false) {
    val graph = LocalContext.current.graph
    // Die Fernbedienung liegt stundenlang mit dunklem Bildschirm da: Was sie nicht zuverlässig kann, bietet sie nicht an.
    if (!BuildConfig.V4 || graph.remote) return
    val reminders = graph.reminders
    // Was ein Kind um diese Zeit nicht schauen darf, daran erinnert auch nichts.
    val late = graph.user.active.let { it.child && it.access.daytimeOnly } && !KidsPolicy.daytime(program.start)
    if (late) return
    // Dieselbe Stelle zeigt nacheinander verschiedene Sendungen: Der Zustand gehört zur Sendung, nicht zur Stelle.
    val on by key(channel.key, program) { reminders.notes.rememberPart { it.find(it.active, channel, program) != null } }
    val toast = rememberToast()
    val touch = rememberTouch()
    fun toggle() = when (reminders.toggle(channel, program)) {
        Reminders.Answer.ON -> { touch(Feel.DONE); if (!reminders.allowed() && !reminders.permitNow()) toast("Gemerkt. Benachrichtigungen sind aus, darum erinnert dich nur die offene App.") else Unit }
        Reminders.Answer.OFF -> touch(Feel.SOFT)
        Reminders.Answer.FULL -> { touch(Feel.NO); toast("Mehr als ${Reminders.LIMIT} Erinnerungen gehen nicht. Entferne zuerst eine.") }
    }
    // Vorgelesen heisst sie immer gleich, und der Zustand steht dahinter.
    val press = Modifier.clip(CircleShape).then(if (wide) Modifier.background(Glass) else Modifier).toggleable(on, role = Role.Switch) { toggle() }
        .semantics { contentDescription = "An ${program.title} um ${clock(program.start)} erinnern"; stateDescription = if (on) "Ein" else "Aus" }
    val icon = if (on) R.drawable.ic_bell_on else R.drawable.ic_bell
    val tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    if (wide) Row(modifier.then(press).heightIn(min = 48.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(icon, null, Modifier.size(20.dp), tint); Spacer(Modifier.width(8.dp)); Text(if (on) "Du wirst erinnert" else "Erinnern", style = MaterialTheme.typography.labelLarge)
    } else Box(modifier.then(press).size(48.dp), Alignment.Center) { AppIcon(icon, null, tint = tint) }
}
