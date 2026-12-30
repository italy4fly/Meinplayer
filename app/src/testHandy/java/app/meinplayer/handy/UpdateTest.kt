package app.meinplayer.handy

import android.app.Application
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.AppRobot
import app.meinplayer.core.CategoryRule
import app.meinplayer.data.CastMode
import app.meinplayer.data.Shared
import app.meinplayer.data.UserStore
import app.meinplayer.data.shared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.TemporaryFolder
import org.robolectric.annotation.Config
import java.io.File

/** Was Version 3.2 gespeichert hat, muss nach dem Update auf 4.0 unverändert da sein. */
@Config(qualifiers = "w360dp-h780dp-320dpi")
class UpdateTest : AppRobot() {
    /** Genau so schreibt 3.2 seine Datei: ohne die Felder, die erst mit 4.0 dazugekommen sind. */
    private val old = """{"version":2,"activeId":"p1","profiles":[
        {"id":"p1","name":"Anna","color":3,"data":{"favorites":["live:zdf","movie:1"],"recentChannels":["rtl"],
          "progress":{"movie:2":{"positionMs":3000000,"durationMs":8000000,"updatedAt":${System.currentTimeMillis() - 86_400_000}},"episode:101":{"positionMs":60000,"durationMs":3060000,"updatedAt":1789000000000,"seriesId":1,"season":1,"episode":1,"title":"Geheimnisse","extension":"mkv"}},
          "variants":{"zdf":11},"hiddenSeries":{"4":1788000000000},"settings":{"castMode":"PHONE","hideAdult":true,"autoNext":false,"haptics":false,"intro":true},
          "views":[{"key":"zdf","startedAt":1789000000,"secs":1800}],"dismissed":["movie:9"]},
         "look":{"figure":2,"skin":3,"hair":1,"hairColor":4,"face":1,"extra":2},"marks":{"favorites":{"live:zdf":1789000000000,"movie:1":1788000000000},"settings":1787000000000}},
        {"id":"p2","name":"Mia","color":1,"child":true,"access":{"allowed":[{"id":"live:kika","name":"kika"}],"daytimeOnly":false,"confirmed":true}}],
        "rules":{"live|DE | DOKU":"SHOW"},"castMode":"DIRECT","pin":{"salt":"c2Fseg==","hash":"aGFzaA=="},"introSeen":true,"intro":false,"stillThere":false,"expirySeen":1800000000,
        "removed":{"p3":1786000000000},"ruleMarks":{"live|DE | DOKU":1787000000000},"pinMark":1786500000000,"link":"c2NobHVlc3NlbA=="}"""
    @get:Rule(order = -2) val dir = TemporaryFolder()
    // Vor der App: So liegt die Datei schon da, wenn die neue Version zum ersten Mal öffnet.
    @get:Rule(order = -1) val delivered = object : ExternalResource() {
        override fun before() = File(ApplicationProvider.getApplicationContext<Application>().filesDir, "family.json").writeText(old)
    }

    @Test fun everythingIsStillThere() {
        val f = graph.user.family.value
        assertEquals(listOf("Anna", "Mia"), f.profiles.map { it.name }); assertEquals("p1", f.activeId)
        val anna = f.profiles[0]; val mia = f.profiles[1]
        assertEquals(listOf("live:zdf", "movie:1"), anna.data.favorites); assertEquals(listOf("rtl"), anna.data.recentChannels)
        assertEquals(3_000_000L, anna.data.progress.getValue("movie:2").positionMs); assertEquals("Geheimnisse", anna.data.progress.getValue("episode:101").title)
        assertEquals(mapOf("zdf" to 11), anna.data.variants); assertEquals(setOf(4), anna.data.hiddenSeries.keys); assertEquals(1, anna.data.views.size); assertEquals(listOf("movie:9"), anna.data.dismissed)
        assertTrue(!anna.data.settings.autoNext && !anna.data.settings.haptics); assertEquals(3, anna.look?.skin); assertEquals(1789000000000, anna.marks.favorites["live:zdf"])
        assertTrue(mia.child && mia.access.confirmed && !mia.access.daytimeOnly); assertEquals("live:kika", mia.access.allowed.single().id)
        assertEquals(mapOf("live|DE | DOKU" to CategoryRule.SHOW), f.rules); assertEquals(CastMode.DIRECT, f.castMode); assertEquals("aGFzaA==", f.pin?.hash)
        assertTrue(f.introSeen && !f.intro && !f.stillThere); assertEquals("Die Kopplung bleibt", "c2NobHVlc3NlbA==", f.link); assertEquals(setOf("p3"), f.removed.keys)
        assertTrue("Neues hat seinen gewohnten Vorgabewert", f.tellOthers)
        // Und damit geht es weiter: Der angefangene Film steht auf der Startseite.
        login(); waitFor("Mach da weiter, wo du warst"); shot("h13-nach-dem-update")
        assertTrue(ui.onAllNodesWithText("Das Boot").fetchSemanticsNodes().isNotEmpty())
    }

    /** Geräte mit 3.2 gleichen weiter ab: Was sie schicken, versteht 4.0, und was 4.0 schickt, enthält nichts, das sie brauchen und nicht bekommen. */
    @Test fun devicesWith32KeepSyncing() {
        fun store(name: String, content: String?) = dir.newFolder(name).let { d -> content?.let { File(d, "family.json").writeText(it) }; UserStore(d, CoroutineScope(Dispatchers.Unconfined)) }
        val phone = store("alt", old); val new = store("neu", old)
        new.toggleFavorite("movie:7"); phone.toggleFavorite("movie:5")
        new.merge(Shared.of(phone.family.value.shared().bytes())); phone.merge(Shared.of(new.family.value.shared().bytes()))
        assertEquals(setOf("movie:7", "movie:5", "live:zdf", "movie:1"), new.data.value.favorites.toSet()); assertEquals(new.data.value.favorites.toSet(), phone.data.value.favorites.toSet())
        assertEquals("Beide sind auf demselben Stand", new.family.value.shared().digest(), phone.family.value.shared().digest())
        // Diese Felder kennt 3.2: Stehen andere darin, dürfen sie dort nicht Pflicht sein, und keines davon darf fehlen.
        val sent = String(new.family.value.shared().bytes())
        for (field in listOf("profiles", "removed", "rules", "ruleMarks", "pin", "pinMark", "favorites", "progress", "marks", "access")) assertNotNull(field, Regex("\"$field\":").find(sent))
        assertTrue("Einstellungen des Geräts gehen niemanden sonst etwas an", "tellOthers" !in sent && "c2NobHVlc3NlbA==" !in sent)
    }
}
