package app.abyssal

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import app.abyssal.game.AnomalyKind
import app.abyssal.game.GameEngine
import app.abyssal.game.GameState
import app.abyssal.game.SonarWave
import app.abyssal.ui.DeepSeaView
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Zeichnet jede besondere Szene einmal; die Bilder liegen unter build/screenshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w800dp-h420dp-land-xhdpi")
class SceneTest {
    @get:Rule val rule = createComposeRule()

    @Test fun alleSzenenLassenSichZeichnen() {
        val start = GameEngine.start(GameEngine.newGame(3))
        val canyon = start.sector.canyon
        val lit = start.copy(
            vx = 6f,
            sector = start.sector.copy(
                rocks = start.sector.rocks.map { it.copy(revealedUntil = 5.0) },
                zones = start.sector.zones.map { it.copy(revealedUntil = 5.0) },
                anomalies = start.sector.anomalies.mapIndexed { i, a -> a.copy(revealedUntil = 5.0, kind = AnomalyKind.entries[i % 3], left = a.total * 0.6f) },
            ),
        )
        fun at(s: GameState, x: Float) = s.copy(distance = x, depth = canyon.center(x))
        val anomaly = lit.sector.anomalies[3]
        val zone = lit.sector.zones[1]
        val scenes = mapOf(
            "scan" to at(lit, anomaly.x - 22f).copy(depth = anomaly.y + 6f, scanTarget = anomaly.id),
            "druckzone" to at(lit, zone.x - 35f).copy(waves = listOf(SonarWave(zone.x - 40f, canyon.center(zone.x - 40f), 45f, 94f))),
            "leviathan" to at(start, 500f).copy(threat = 0.95f),
            "angriff" to at(start, 600f).copy(sinceStrike = 0.4f, shake = 0.9f, hull = 20f, invulnerable = 1f),
            "station" to at(start, 975f),
        )
        val state = mutableStateOf(start)
        val clock = mutableDoubleStateOf(4.0)
        rule.setContent { DeepSeaView(state, clock, Modifier.fillMaxSize()) }
        val dir = File("build/screenshots").apply { mkdirs() }
        for ((name, scene) in scenes) {
            state.value = scene
            rule.waitForIdle()
            val image = rule.onRoot().captureToImage().asAndroidBitmap()
            assertTrue(image.width > 0)
            File(dir, "szene-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
