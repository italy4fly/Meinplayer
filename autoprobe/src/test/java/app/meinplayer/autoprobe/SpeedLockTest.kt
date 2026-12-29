package app.meinplayer.autoprobe

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedLockTest {
    private var now = 1_000_000L
    private val lock = SpeedLock { now }
    private fun drive(kmh: Float, seconds: Int) = repeat(seconds) { now += 1_000; lock.speed(kmh) }

    @Test fun standingNeverLocks() { drive(0f, 60); drive(4.9f, 10); assertFalse(lock.locked) }
    @Test fun rollingLocksAtOnce() { drive(0f, 5); drive(5.5f, 1); assertTrue(lock.locked); assertFalse(lock.release()) }

    @Test fun needsSeveralSecondsStillAndATap() {
        drive(30f, 3); drive(0f, 5)
        assertFalse("Vier Sekunden Stillstand reichen nicht", lock.release())
        drive(0f, 1); assertTrue(lock.mayRelease); assertTrue("Ohne Tipp bleibt es gesperrt", lock.locked)
        assertTrue(lock.release()); assertFalse(lock.locked)
    }
    @Test fun creepingStartsTheCountAgain() { drive(30f, 1); drive(0f, 5); drive(4f, 1); drive(0f, 5); assertFalse(lock.release()); drive(0f, 1); assertTrue(lock.release()) }
    @Test fun gapStartsTheCountAgain() { drive(30f, 1); drive(0f, 2); now += 60_000; drive(0f, 3); assertFalse(lock.release()) }
    @Test fun lostSignalKeepsItLocked() { drive(30f, 1); drive(0f, 7); now += 20_000; assertFalse(lock.signal); assertFalse(lock.release()); assertTrue(lock.locked) }
    @Test fun nonsenseIsIgnored() { lock.speed(Float.NaN); lock.speed(-1f); lock.speed(Float.POSITIVE_INFINITY); assertFalse(lock.locked); assertFalse(lock.signal) }

    @Test fun reopeningDoesNotHelpWhileDriving() {
        drive(30f, 1); now += 14 * 60_000; lock.reopened(); assertTrue("Auch nach einem langen Tunnel", lock.locked)
        now += 2 * 60_000; lock.reopened(); assertFalse("In der Tiefgarage darf es nicht für immer zu bleiben", lock.locked)
    }
}
