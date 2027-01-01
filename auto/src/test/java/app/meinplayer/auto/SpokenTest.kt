package app.meinplayer.auto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Kurz auf der Anzeige, ganze Wörter beim Vorlesen. */
class SpokenTest {
    @Test fun episodes() {
        assertEquals("Staffel 2, Folge 5 · noch 23 Min.", spoken("S2 F5 · noch 23 Min.")); assertEquals("Als Nächstes: Abschied · Staffel 12, Folge 118", spoken("Als Nächstes: Abschied · S12 F118"))
        assertNull(spoken("noch 58 Min.")); assertNull(spoken("Extra 2 · noch 5 Min.")); assertNull(spoken("RS2 F5x"))
    }
}
