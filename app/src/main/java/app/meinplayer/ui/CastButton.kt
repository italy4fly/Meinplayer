package app.meinplayer.ui

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.mediarouter.app.MediaRouteButton
import app.meinplayer.graph
import com.google.android.gms.cast.framework.CastButtonFactory

/** Der offizielle Google-Cast-Knopf: öffnet Geräteauswahl bzw. "Verbindung trennen". */
@Composable
fun CastButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    if (context.graph.remote) return TvButton(modifier)
    val available by context.graph.cast.available.collectAsStateWithLifecycle()
    if (!available || LocalInspectionMode.current) return
    AndroidView(
        factory = { c ->
            AppCompatDelegate.setCompatVectorFromResourcesEnabled(true)
            MediaRouteButton(c).apply {
                // Auch ohne gefundenes Gerät sichtbar – sonst sucht man den Knopf vergeblich.
                @Suppress("DEPRECATION") setAlwaysVisible(true)
                CastButtonFactory.setUpMediaRouteButton(c.applicationContext, this)
            }
        },
        modifier = modifier.size(48.dp),
    )
}
