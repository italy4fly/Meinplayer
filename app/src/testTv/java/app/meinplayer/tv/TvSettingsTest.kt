package app.meinplayer.tv

import app.meinplayer.graph
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch-dpad")
class TvSettingsTest : TvRobot() {
    @Test fun settingsAndCategories() {
        login()
        until("Fokus") { focus().isNotEmpty() }
        left(8); down(6); focusOn("Einstellungen"); ok()
        focusOn("Inhalte aktualisieren")
        shot("50-einstellungen")
        down(7); focusOn("4K")
        ok(); until("4K an") { graph.user.family.value.uhd }
        up(); focusOn("Einfacher Ton"); ok(); until("Einfacher Ton an") { graph.user.family.value.plainSound }
        up(5); focusOn("Kategorien"); ok()
        focusOn("Live-TV")
        right()
        until("Fokus auf Kategorie") { "|" in focus() }
        shot("51-kategorien")
        back(); focusOn("Kategorien")
        down(8); focusOn("Abmelden"); ok()
        see("Abmelden?")
        focusOn("Abbrechen")
        shot("52-abmelden")
        right(); ok()
        see("Willkommen")
    }
}
