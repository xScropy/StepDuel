package app.stepduel.walk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkTrackerTest {
    private val metersPerDegree = 111_194.93
    private fun north(timeMs: Long, meters: Double, accuracy: Float = 5f) = Fix(timeMs, meters / metersPerDegree, 0.0, accuracy)

    /** Walks north at [mps], one fix every 2 s. */
    private fun WalkTracker.walk(fromS: Int, toS: Int, mps: Double, offset: Double = 0.0) {
        for (s in fromS..toS step 2) onFix(north(s * 1000L, offset + (s - fromS) * mps))
    }

    @Test fun `measures distance, speed and pace`() {
        val t = WalkTracker(0.7).apply { resume(0); walk(0, 600, 1.5) }
        val s = t.snapshot(600_000)
        assertEquals(900.0, s.meters, 9.0)
        assertEquals(1.5, s.speedMps!!, 0.1)
        assertEquals(667, paceSeconds(1.5)!! + 1)
        assertFalse(s.estimated)
    }

    @Test fun `standing still adds almost nothing`() {
        val t = WalkTracker(0.7).apply { resume(0) }
        for (s in 0..600 step 2) t.onFix(north(s * 1000L, if (s % 4 == 0) 0.0 else 2.5, 8f))
        val s = t.snapshot(600_000)
        assertEquals(0.0, s.meters, 0.01)
        assertNull(paceSeconds(s.speedMps))
    }

    @Test fun `ignores GPS jumps and inaccurate fixes`() {
        val t = WalkTracker(0.7).apply { resume(0); walk(0, 100, 1.5) }
        val before = t.snapshot(100_000).meters
        t.onFix(north(102_000, 5_000.0)); t.onFix(north(104_000, 900.0, accuracy = 80f))
        assertEquals(before, t.snapshot(104_000).meters, 0.01)
    }

    @Test fun `uses steps when there is no GPS`() {
        val t = WalkTracker(0.7).apply { resume(0) }
        for (s in 0..100) t.onCounter(5_000L + s * 2, s * 1000L)
        val s = t.snapshot(100_000)
        assertEquals(200, s.steps); assertEquals(140.0, s.meters, 0.01)
        assertEquals(1.4, s.speedMps!!, 0.1); assertTrue(s.estimated)
    }

    @Test fun `GPS loss and return never measures the same ground twice`() {
        val t = WalkTracker(0.75).apply { resume(0) }
        for (s in 0..300) {
            t.onCounter(s * 2L, s * 1000L) // 1.5 m/s by steps as well
            if (s % 2 == 0 && s !in 100..200) t.onFix(north(s * 1000L, s * 1.5))
        }
        assertEquals(450.0, t.snapshot(300_000).meters, 25.0)
    }

    @Test fun `pause stops time, distance and steps`() {
        val t = WalkTracker(0.7).apply { resume(0); onCounter(100, 0); walk(0, 60, 1.5) }
        t.pause(60_000)
        val paused = t.snapshot(500_000)
        t.onCounter(400, 200_000); t.onFix(north(300_000, 700.0))
        t.resume(500_000); t.onCounter(410, 501_000); t.walk(500, 520, 1.5, offset = 700.0)
        val s = t.snapshot(520_000)
        assertEquals(60_000, paused.activeMs); assertNull(paused.speedMps)
        assertEquals(80_000, s.activeMs); assertEquals(10, s.steps)
        assertEquals(paused.meters + 30, s.meters, 10.0)
    }

    @Test fun `finds the fastest kilometre`() {
        val t = WalkTracker(0.7).apply { resume(0) }
        assertNull(t.fastestKmMs())
        t.walk(0, 1000, 1.0); t.walk(1002, 1502, 2.0, offset = 1002.0); t.walk(1504, 2504, 1.0, offset = 2006.0)
        assertNotNull(t.fastestKmMs()); assertEquals(500_000.0, t.fastestKmMs()!!.toDouble(), 15_000.0)
    }
}
