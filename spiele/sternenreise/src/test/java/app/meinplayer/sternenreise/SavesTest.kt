package app.meinplayer.sternenreise

import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Was für MeinPlayer als „gespielt“ zählt, und die angefangene Runde im Spielstand. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SavesTest {
    private val fresh = """{"v":1,"name":"Sternenkind","settings":{"voice":true,"sound":true,"auto":true,"capsOnly":false,"adapt":true,"explain":false,"slow":false,"calm":false,"len":5,"plan":4,"planStop":false,"theme":"mix"},"games":{"plus":{"level":1,"good":0,"rounds":0,"hist":[]},"read":{"level":1,"good":0,"rounds":0,"hist":[]}},"stickers":[],"seen":[],"day":{"date":"","rounds":0,"extra":0},"stars":0}"""
    /** So hat 4.7 eine gespielte Runde gespeichert. */
    private val played = """{"v":1,"name":"Sternenkind","settings":{"voice":true,"sound":true,"auto":true,"capsOnly":false,"adapt":true,"explain":false,"slow":true,"calm":false,"len":5,"plan":4,"planStop":false,"theme":"mix"},"games":{"plus":{"level":2,"good":1,"rounds":9,"hist":[80,100]},"read":{"level":1,"good":0,"rounds":0,"hist":[]}},"stickers":["🚀","🦊"],"seen":["plus-1"],"day":{"date":"2026-12-30","rounds":2,"extra":0},"stars":45}"""
    private fun core(json: String) = JourneySaves.core("sternenreise 1\n$json")
    private fun changed(json: String, act: JSONObject.() -> Unit) = JSONObject(json).apply(act).toString()
    private fun store() = Store(ApplicationProvider.getApplicationContext(), "spielen/sternenreise-a.txt", "sternenreise")
    private val round = """{"id":"plus","level":1,"len":5,"done":3,"recent":["3 + 1"]}"""

    @Test fun lookingAroundIsNothing() {
        assertEquals("", core(fresh)); assertEquals("", core("{}")); assertEquals("", core(changed(fresh) { put("seen", org.json.JSONArray(listOf("plus-1"))); put("day", JSONObject("{\"date\":\"2026-12-31\",\"rounds\":0,\"extra\":1}")); put("runde", JSONObject(round)) }))
        assertNull(core("{")); assertNull(JourneySaves.core("Unsinn")); assertNull(JourneySaves.core("")); assertEquals("Noch keine Sterne", JourneySaves.line("sternenreise 1\n$fresh")); assertEquals("Noch keine Sterne", JourneySaves.line("Unsinn"))
    }
    @Test fun starsStickersLevelsAndTheParentsSettingsCount() {
        val before = core(played)!!; assertNotEquals("", before)
        assertEquals("Der nächste Tag, eine Runde und eine Erklärung ändern nichts", before, core(changed(played) { put("day", JSONObject()); put("runde", JSONObject(round)); put("seen", org.json.JSONArray()) })); assertEquals("Aufgeschrieben in anderer Reihenfolge", before, core(JSONObject().also { o -> JSONObject(played).let { p -> p.keys().asSequence().toList().reversed().forEach { o.put(it, p.get(it)) } } }.toString()))
        for (act in listOf<JSONObject.() -> Unit>({ put("stars", 50) }, { put("stickers", org.json.JSONArray(listOf("🚀"))) }, { getJSONObject("games").getJSONObject("plus").put("level", 3) }, { getJSONObject("games").getJSONObject("read").put("rounds", 1) }, { getJSONObject("settings").put("plan", 0) })) assertNotEquals(before, core(changed(played, act)))
        assertEquals("45 Sterne, 2 Sticker", JourneySaves.line("sternenreise 1\n$played")); assertEquals("1 Stern", JourneySaves.line("sternenreise 1\n{\"stars\":1}"))
    }
    /** Nach „Alles zurücksetzen“ stellen die Eltern oft gleich wieder etwas ein. Weniger Sterne oder Sticker gibt es sonst nie. */
    @Test fun startingOverIsNoticed() {
        fun anew(was: String, now: String) = JourneySaves.anew("sternenreise 1\n$was", "sternenreise 1\n$now")
        assertTrue(anew(played, fresh)); assertTrue(anew(played, changed(fresh) { put("name", "Kind") })); assertTrue(anew(played, changed(fresh) { put("stars", 50); put("stickers", org.json.JSONArray(listOf("🐙", "🦁", "🐳"))) }))
        assertFalse(anew(fresh, fresh)); assertFalse(anew(played, changed(played) { put("stars", 50); put("stickers", org.json.JSONArray(listOf("🚀", "🦊", "🐙"))) })); assertFalse(anew(played, changed(played) { getJSONObject("settings").put("plan", 0) })); assertFalse(anew(fresh, played))
    }
    /** Was der Knopf löscht, geht überall mit. Der Satz darüber darf nichts anderes versprechen. */
    @Test fun theResetSaysWhatItDoes() {
        val text = File("src/main/assets/sternenreise/index.html").readText().substringAfter("<h2>Neu anfangen</h2>").substringBefore("btn-reset")
        assertFalse("auf diesem Gerät" in text); assertTrue("auf allen verbundenen Geräten" in text); assertTrue("„Aufgehobene Spielstände“" in text)
    }
    /** Kennt der Vergleich den Anfang der Seite nicht mehr, wäre schon ihr Öffnen ein eigener Stand. */
    @Test fun thePageStartsLikeThis() {
        val page = File("src/main/assets/sternenreise/index.html").readText(); val settings = JSONObject(Regex("settings: (\\{[^}]*\\})").find(page.substringAfter("function freshStore()"))!!.groupValues[1]); val known = FRESH.getJSONObject("settings")
        assertEquals(settings.keys().asSequence().toSet(), known.keys().asSequence().toSet()); for (k in settings.keys()) assertEquals(k, settings.get(k).toString(), known.get(k).toString())
        val game = JSONObject(Regex("games\\[g.id\\] = (\\{[^}]*\\})").find(page)!!.groupValues[1]); assertEquals(FRESH_GAME.toString(), game.toString())
    }

    @Test fun theRoundTravelsWithTheSaveAndThePageNeverSeesIt() {
        store().apply { save(played); this.round = this@SavesTest.round; assertEquals(played, load()); save(changed(played) { put("stars", 46) }); flush(); close() }
        store().apply { assertFalse("runde" in load()!!); assertEquals(46, JSONObject(load()!!).getInt("stars")); assertEquals(JSONObject(this@SavesTest.round).toString(), round); round = ""; flush(); assertFalse("runde" in file.readText()); assertEquals(46, JSONObject(load()!!).getInt("stars")); close() }
        store().apply { assertEquals("", round); close() }
    }
    @Test fun aRoundBeforeTheFirstSaveAndADamagedOne() {
        store().apply { round = this@SavesTest.round; assertNull(load()); flush(); close() }; store().apply { assertNull(load()); assertEquals(5, JSONObject(round).getInt("len")); round = "{kaputt"; flush(); close() }
        store().apply { assertEquals("", round); file.writeText("sternenreise 1\n{\"stars\":3,\"runde\":7}"); close() }; store().apply { assertEquals("", round); assertEquals(3, JSONObject(load()!!).getInt("stars")); close() }
    }
    /** So liegt ein Stand aus 4.7 da: Er kommt unverändert zur Seite. */
    @Test fun aSaveOf47IsStillWhole() { store().apply { file.writeText("sternenreise 1\n$played"); assertEquals(played, load()); assertEquals("", round); assertTrue(slow); close() } }
}
