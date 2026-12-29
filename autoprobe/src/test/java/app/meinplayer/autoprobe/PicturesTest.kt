package app.meinplayer.autoprobe

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Bilder aller Seiten in vier Auto-Grössen und auf dem Handy: autoprobe/build/outputs/roborazzi */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PicturesTest {
    @get:Rule val ui = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<ProbeApp>()
    private val still = BitmapFactory.decodeStream(javaClass.getResourceAsStream("/filmbild.jpg")).asImageBitmap()
    private fun shot(name: String) { ui.waitForIdle(); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/$name.png") }

    private fun car(w: Int, h: Int, dpi: Int = 160) {
        val wDp = w * 160 / dpi; val hDp = h * 160 / dpi
        var now = 1_000_000L; val lock = SpeedLock { now }; val session = Session(FakeFilm(), lock, app.store)
        val info = androidx.compose.runtime.mutableStateOf(Info("$w × $h px, $dpi dpi", "1280 × 720", 0, true, "Android Auto und GPS"))
        ui.setContent { CarScreen(session, info.value) { Image(still, null, Modifier.fillMaxSize(), contentScale = if (session.fill) ContentScale.Crop else ContentScale.Fit) } }
        val size = "${w}x$h" + if (dpi != 160) "-$dpi" else ""
        shot("auto-$size-1-start")
        ui.onNodeWithText("Film starten").assertHeightIsAtLeast(76.dp).performClick()
        shot("auto-$size-2-film")
        val names = listOf("−10 s", "Pause", "+10 s", "Ausfüllen", "Beenden")
        val places = names.map { ui.onNode(hasText(it) and hasClickAction()).assertHeightIsAtLeast(76.dp).getUnclippedBoundsInRoot() }
        places.zipWithNext { a, b -> assertTrue("Knöpfe zu nah: $places", b.left - a.right >= 23.5.dp || b.top - a.bottom >= 23.5.dp) }
        assertTrue("Am Rand: $places", places.all { it.left >= 23.5.dp && it.right <= (wDp - 23).dp && it.bottom <= (hDp - 23).dp })
        ui.onNodeWithText("Ausfüllen").performClick(); assertTrue(session.fill)
        ui.onNodeWithText("Pause").performClick(); shot("auto-$size-3-pause-ausgefuellt")
        ui.runOnIdle { session.film.seekTo(42_000) }
        ui.onNodeWithText("Beenden").performClick(); assertEquals(Page.START, session.page)
        ui.onNodeWithText("Weiter bei 0:42").assertHeightIsAtLeast(76.dp).assertIsDisplayed(); ui.onNodeWithText("Andere Bildart").assertHeightIsAtLeast(76.dp).assertIsDisplayed(); shot("auto-$size-4-weiter")
        ui.runOnIdle { session.speed(20f); info.value = info.value.copy(signal = true) }
        ui.onNodeWithText("Sperre aufheben").assertIsNotEnabled(); shot("auto-$size-5-gesperrt")
        ui.runOnIdle { repeat(7) { now += 1_000; lock.speed(0f) }; info.value = info.value.copy(mayRelease = lock.mayRelease) }
        ui.onNodeWithText("Sperre aufheben").performClick(); assertEquals(Page.START, session.page)
    }

    @Test @Config(qualifiers = "w1548dp-h583dp-land-mdpi") fun wide() = car(1548, 583)
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun ultraWide() = car(1920, 720)
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun normal() = car(1280, 720)
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun small() = car(800, 480)

    // Dichter gemeldete Anzeigen haben weniger Platz; hochkant ist eine der Grössen, die Google zu prüfen verlangt.
    @Test @Config(qualifiers = "w1032dp-h389dp-land-hdpi") fun wideAndDense() = car(1548, 583, 240)
    @Test @Config(qualifiers = "w1920dp-h484dp-land-mdpi") fun strip() = car(1920, 484)
    @Test @Config(qualifiers = "w521dp-h960dp-port-xhdpi") fun portrait() = car(1042, 1920, 320)
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi", fontScale = 1.8f) fun smallWithHugePhoneFont() = car(800, 480)

    @Test @Config(qualifiers = "w1548dp-h583dp-land-mdpi") fun onThePhoneThereIsNoStartButton() {
        val session = Session(FakeFilm(), SpeedLock { 0 }, app.store).apply { placed(false) }
        ui.setContent { CarScreen(session, Info("2076 × 2152 px, 390 dpi", lock = "nur Android Auto (kein GPS-Signal)")) {} }
        ui.onNodeWithText("Film starten").assertDoesNotExist(); shot("auto-seite-auf-dem-handy")
    }

    /** Ein Anruf hält den Film an, während die Knöpfe verborgen sind: Dann müssen sie wieder da sein. */
    @Test @Config(qualifiers = "w1548dp-h583dp-land-mdpi") fun buttonsComeBackWhenSomethingElsePauses() {
        val film = FakeFilm(); val session = Session(film, SpeedLock { 0 }, app.store)
        ui.setContent { CarScreen(session, Info()) {} }
        ui.runOnIdle { session.start() }; ui.waitForIdle(); ui.mainClock.advanceTimeBy(7_000); ui.onNodeWithText("Pause").assertDoesNotExist()
        ui.runOnIdle { film.pause() }; ui.onNodeWithText("Weiter").assertIsDisplayed()
        ui.tapMiddle(); ui.onNodeWithText("Weiter").assertIsDisplayed()
    }
    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.tapMiddle() = onNode(isRoot()).performTouchInput { click(center) }

    /** Beide Bildarten bekommen wirklich die Fläche, die ihr Name verspricht. */
    @Test fun secondPictureKindIsATexture() {
        val view = android.view.LayoutInflater.from(app).inflate(R.layout.film_textur, null) as androidx.media3.ui.PlayerView
        assertTrue(view.videoSurfaceView is android.view.TextureView); assertTrue(!view.useController)
        assertTrue(androidx.media3.ui.PlayerView(app).videoSurfaceView is android.view.SurfaceView)
    }

    private fun phone(name: String, result: Boolean) {
        app.store.clear()
        if (result) listOf("Geöffnet auf einer zweiten Anzeige (Auto): 1548 × 583 px, 160 dpi, 60 Hz", "Berührung angekommen", "Film gestartet bei 0:00", "Erstes Bild an die Anzeige übergeben (1280 × 720)", "Ton läuft",
            "Angehalten bei 0:42: Seite nicht mehr im Vordergrund, Handy dunkel und gesperrt", "Seite nicht mehr sichtbar, Handy dunkel und gesperrt", "GPS-Sperre: Das Auto rollt").forEach(app.store::log)
        ui.setContent { PhoneScreen(app.store, false, null, {}, {}, {}, result) }; shot(name)
    }
    // Hohe Bilder, damit auch der untere Teil der Anleitung zu sehen ist.
    @Test @Config(qualifiers = "w393dp-h1500dp-xhdpi") fun phoneWholeGuide() = phone("handy-anleitung-ganz", false)
    @Test @Config(qualifiers = "w393dp-h852dp-xhdpi") fun phoneGuide() = phone("handy-anleitung", false)
    @Test @Config(qualifiers = "w393dp-h852dp-xhdpi") fun phoneResult() = phone("handy-ergebnis", true)
    @Test @Config(qualifiers = "w840dp-h800dp-xhdpi") fun phoneUnfolded() = phone("handy-aufgeklappt", false)
}
