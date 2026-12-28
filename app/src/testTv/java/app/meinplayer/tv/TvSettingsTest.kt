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
        down(9); focusOn("Dieses Gerät abmelden"); ok()
        see("Abmelden?")
        focusOn("Abbrechen")
        shot("52-abmelden")
        right(); ok()
        see("Willkommen")
    }

    @Test fun severalLoginsAreShownButNotChanged() {
        server.others["bert"] = "bertgeheim"; server.active["bert"] = 1; server.days["anna"] = 3
        login()
        kotlinx.coroutines.runBlocking { graph.repository.add(app.meinplayer.core.Credentials(server.address.trimEnd('/'), "bert", "bertgeheim")) }
        until("zwei") { graph.repository.logins.size == 2 }
        see("Zugang 1 läuft in 3 Tagen ab"); shot("53-ablauf")
        until("Fokus") { focus().isNotEmpty() }
        left(8); down(6); focusOn("Einstellungen"); ok(); focusOn("Inhalte aktualisieren")
        down(10); focusOn("Dieses Gerät abmelden")
        see("Zugang 2"); see("Belegt"); shot("54-zugaenge")
    }

    @Test fun theTvCanShareItsLogins() {
        login()
        ui.runOnUiThread { graph.user.lead(java.util.Base64.getEncoder().encodeToString(ByteArray(32) { 7 })) }
        until("Fokus") { focus().isNotEmpty() }
        left(8); down(6); focusOn("Einstellungen"); ok(); focusOn("Inhalte aktualisieren")
        down(10); focusOn("Zugänge auf allen Geräten"); ok()
        see("Zugänge auf alle Geräte?"); focusOn("Abbrechen"); shot("55-verteilen"); right(); ok()
        until("geteilt") { graph.logins.ring.value!!.share }
        focusOn("Zugänge auf allen Geräten"); ok(); until("wieder aus") { !graph.logins.ring.value!!.share }
    }
}
