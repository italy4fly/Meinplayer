package app.meinplayer.spielen

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import app.meinplayer.spiel.Tune
import app.meinplayer.spiel.radioAir
import app.meinplayer.spiel.radioSet

// Was die Karte am Handy und die am Fernseher gemeinsam haben.

/** @param night für heute ist genug gespielt */
class RadioLook(val rule: RadioRule, stand: RadioSet.Stand, val night: Boolean) {
    /** Läuft nichts, steht hier der Sender, mit dem es losginge. */
    val station = if (stand.tune == Tune.OFF || night) rule.first ?: stand.station else stand.station
    val tune = if (night) Tune.ASLEEP else stand.tune
    val on = tune == Tune.PLAYING || tune == Tune.SEARCHING
    val title = when (tune) { Tune.PLAYING -> station.name; else -> "Kinderradio" }
    val line = when {
        night -> "Das Radio schläft. Morgen spielt es wieder."
        tune == Tune.PLAYING -> "Das Radio spielt."
        tune == Tune.SEARCHING -> "Einen Moment, gleich spielt es."
        tune == Tune.ASLEEP -> "Das Radio schläft gerade."
        else -> "Musik für dich."
    }
}

/** Der Himmel und die Hügel des Senders. */
@Composable
internal fun Meadow(station: Station, night: Boolean, modifier: Modifier) = Canvas(modifier.clipToBounds()) { meadow(station, night) }

/** Das Radio mit seinem Gesicht. Bewegt wird nur, was um es herum fliegt, und auch das nur, solange es spielt oder schläft. */
@Composable
internal fun RadioFace(tune: Tune, modifier: Modifier) {
    Canvas(modifier) { radioSet(tune) }
    if (tune != Tune.PLAYING && tune != Tune.ASLEEP) return
    if (remember { !ValueAnimator.areAnimatorsEnabled() }) Canvas(modifier) { radioAir(tune, .55f) }
    else { val turn by rememberInfiniteTransition(label = "Noten").animateFloat(.55f, 1.55f, infiniteRepeatable(tween(7_000, easing = LinearEasing)), label = "Noten"); Canvas(modifier) { radioAir(tune, turn % 1f) } }
}

/** Das Bild eines Senders. */
internal fun DrawScope.stationPicture(station: Station, night: Boolean) { meadow(station, night); inset(size.width * .13f) { station.sign(this) } }

/**
 * Für Eltern: was gerade gilt.
 * @param plays „Spielen“ ist in diesem Profil zu sehen
 * @param elsewhere nur auf diesem Gerät nicht, auf den verbundenen schon: Dort spielt auch das Radio
 */
internal fun RadioRule.summary(plays: Boolean, elsewhere: Boolean = false) = when {
    !plays && !elsewhere -> "Aus, weil „Spielen“ aus ist"
    !on -> "Aus"
    stations.isEmpty() -> "Kein Sender gewählt"
    !plays -> AWAY_TEXT
    else -> stations.map { it.name }.let { if (it.size == 1) it[0] else it.dropLast(1).joinToString() + " und " + it.last() }
}
internal const val RADIO_TEXT = "Musik unter „Spielen“, auch neben einem Spiel"
