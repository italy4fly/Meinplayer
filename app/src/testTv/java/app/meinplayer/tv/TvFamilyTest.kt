package app.meinplayer.tv

import app.meinplayer.graph
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import org.robolectric.Shadows.shadowOf
import android.os.Looper
import app.meinplayer.ui.Screen
import app.meinplayer.ui.NavViewModel
import androidx.lifecycle.ViewModelProvider
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch-dpad")
class TvFamilyTest : TvRobot() {
    @Test fun childNeedsPinToLeave() {
        login()
        until("Fokus") { focus().isNotEmpty() }
        left(8); up(6); focusOn("Ich"); ok()
        see("Wer schaut?")
        shot("60-wer-schaut")
        right(); focusOn("Hinzufügen"); ok()
        focusOn("Name"); ok()
        type("mia"); down(5); focusOn("Fertig"); ok()
        focusOn("Mia"); shot("62-profil")
        down(); focusOn("Avatar gestalten"); ok(); see("Überrasch mich")
        focusOn("Figur"); until("Fuchs") { if ("Fuchs" in focus()) true else { ok(); false } }
        shot("62b-avatar"); back(); focusOn("Avatar gestalten")
        until("Kind") { if ("Kind" in focus()) true else { down(); false } }; ok(); down(); focusOn("Weiter"); ok()
        see("Eltern-PIN")
        shot("61-pin")
        type("2580"); see("wiederholen"); type("2580")
        see("Was darf Mia sehen?")
        focusOn("Freigeben")
        shot("63-freigaben")
        up(3); focusOn("Filme"); ok(); right(); ok()
        shot("64-freigaben-filme")
        left(); down(3); focusOn("Freigeben"); ok()
        until("Kind angelegt") { graph.user.family.value.children.singleOrNull()?.access?.confirmed == true }
        assertEquals(3, graph.user.family.value.children.single().look?.figure)
        shot("65-familie")
        // Auf einer Elternseite weggegangen und wiedergekommen: erst die PIN, dann steht der Fokus wieder auf der Seite.
        ui.runOnUiThread { ViewModelProvider(ui.activity)[NavViewModel::class.java].open(Screen.Family) }
        see("PIN vor Erwachsenen"); focusOn("Ich")
        ui.runOnUiThread { graph.pin.lock() }
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        see("Eltern-PIN")
        repeat(140) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60)); ui.mainClock.advanceTimeBy(60) }
        type("2580"); focusOn("Erwachsen")
        ui.runOnUiThread { graph.pin.lock() }
        // Zum Kind wechseln
        until("Leiste") { if ("Ich" in focus() && !sees("Familie")) true else { back(); left(3); up(6); false } }
        ok(); see("Wer schaut?"); right(); focusOn("Mia"); ok()
        until("Mia aktiv") { graph.user.active.name == "Mia" }
        until("Fokus beim Kind") { focus().isNotEmpty() }
        shot("66-kinder")
        // Und zurück: nur mit PIN
        until("Leiste") { left(3); up(6); "Mia" in focus() }
        ok(); see("Wer schaut?"); left(); ok()
        see("Eltern-PIN für")
        type("1111")
        see("nicht die richtige PIN")
        assertEquals("Mia", graph.user.active.name)
        type("2580")
        until("wieder erwachsen") { !graph.user.active.child }
        // Über Nacht aus, während etwas lief: Am Morgen kommt zuerst die Frage, dann die PIN.
        ui.runOnUiThread { graph.repository.library.value!!.let { graph.player.playLive(it.channels[0], it.channels) } }
        until("Player") { graph.player.expanded.value }
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        android.os.SystemClock.sleep(4 * 3_600_000L)
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        see("Wer schaut?")
        assertEquals(null, graph.player.state.value.item)
        focusOn("Ich"); ok(); see("Eltern-PIN für")
    }
}
