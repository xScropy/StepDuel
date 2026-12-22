package app.stepduel.steps

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StepMathTest {
    private val cairo = ZoneId.of("Africa/Cairo")
    private val berlin = ZoneId.of("Europe/Berlin")
    private fun minute(text: String, zone: ZoneId) =
        LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli() / MINUTE_MS

    @Test fun `steps either side of midnight belong to different days`() {
        val byDay = stepsByDay(
            listOf(MinuteSteps(minute("2026-12-21T23:59", cairo), 90), MinuteSteps(minute("2026-12-22T00:00", cairo), 40)), cairo,
        )
        assertEquals(mapOf(LocalDate.of(2026, 12, 21) to 90, LocalDate.of(2026, 12, 22) to 40), byDay)
    }

    @Test fun `days with a clock change keep every step`() {
        for ((day, hours) in listOf(LocalDate.of(2026, 3, 29) to 23, LocalDate.of(2026, 10, 25) to 25)) {
            val from = dayStartMs(day, berlin) / MINUTE_MS
            val to = dayStartMs(day.plusDays(1), berlin) / MINUTE_MS
            assertEquals(hours * 60L, to - from)
            val minutes = (from until to).map { MinuteSteps(it, 1) }
            assertEquals(mapOf(day to hours * 60), stepsByDay(minutes, berlin))
            assertEquals(hours * 60, stepsByHour(minutes, berlin).sum())
        }
    }

    @Test fun `totals use measured distance and estimate the rest`() {
        val t = totals(listOf(MinuteSteps(1, 100, 80.0), MinuteSteps(2, 50)), heightCm = 170)
        assertEquals(150, t.steps)
        assertEquals(80 + 50 * 0.7038, t.meters, 0.001)
        assertEquals(1, t.activeMinutes)
    }

    @Test fun `average ignores days before installation and after today`() {
        val start = LocalDate.of(2026, 12, 1)
        val s = summarize(
            mapOf(LocalDate.of(2026, 12, 20) to 6000, LocalDate.of(2026, 12, 22) to 3000),
            start, start.plusMonths(1), trackingSince = LocalDate.of(2026, 12, 20), today = LocalDate.of(2026, 12, 22),
        )
        assertEquals(PeriodSummary(9000, 3000, LocalDate.of(2026, 12, 20), 6000), s)
    }

    @Test fun `empty period has no best day`() {
        val d = LocalDate.of(2026, 11, 1)
        val s = summarize(emptyMap(), d, d.plusMonths(1), LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 22))
        assertEquals(0, s.total); assertNull(s.bestDay)
    }

    @Test fun `rereading never double counts, even when steps move across an hour`() {
        val stored = listOf(MinuteSteps(599, 100), MinuteSteps(600, 100))
        val fresh = listOf(MinuteSteps(600, 90), MinuteSteps(601, 110))
        assertEquals(fresh, mergeMinutes(stored, fresh))
    }

    @Test fun `expired recorder data does not erase history`() {
        val stored = listOf(MinuteSteps(600, 500), MinuteSteps(660, 300))
        assertEquals(stored, mergeMinutes(stored, emptyList()))
        assertEquals(listOf(stored[0], MinuteSteps(661, 310)), mergeMinutes(stored, listOf(MinuteSteps(661, 310))))
    }

    @Test fun `phone sensor fills in when the recorder stops, for every span`() {
        val spans = listOf(SensorSpan(600, 615, 500), SensorSpan(615, 630, 400))
        assertEquals(900, fillGaps(emptyList(), spans).sumOf { it.steps })
        val filled = fillGaps(listOf(MinuteSteps(602, 480, 350.0)), spans)
        assertEquals(480 + 400, filled.sumOf { it.steps }) // 20 fewer in the first span is normal
    }

    @Test fun `sensor and recorder agreeing changes nothing`() {
        val recorded = listOf(MinuteSteps(600, 100), MinuteSteps(601, 98))
        assertEquals(recorded, fillGaps(recorded, listOf(SensorSpan(595, 610, 205))))
    }

    @Test fun `late recorder data replaces the sensor estimate without counting twice`() {
        val span = listOf(SensorSpan(590, 605, 300))
        val first = mergeMinutes(emptyList(), emptyList(), span)
        assertEquals(300, first.sumOf { it.steps })
        val late = listOf(MinuteSteps(601, 100), MinuteSteps(602, 100), MinuteSteps(603, 95))
        assertEquals(late, mergeMinutes(first, late, span))
    }

    /** Steps taken just after a minute began used to be counted once by each source. */
    @Test fun `steps delivered late, in the minute after a reading began, are counted once`() {
        val span = listOf(SensorSpan(600, 601, 80)) // read at 10:00:48 and 10:01:11
        val first = mergeMinutes(emptyList(), emptyList(), span)
        assertEquals(80, first.sumOf { it.steps })
        val late = listOf(MinuteSteps(601, 80)) // the recorder's version arrives a minute later
        assertEquals(80, mergeMinutes(first, late, span).sumOf { it.steps })
    }

    @Test fun `a number that was too high is corrected`() =
        assertEquals(60, mergeMinutes(listOf(MinuteSteps(600, 95)), listOf(MinuteSteps(600, 60))).sumOf { it.steps })

    @Test fun `sensor span handles first reading, normal use and reboot`() {
        val a = SensorReading(100 * MINUTE_MS, 5_000, 7, 0)
        assertNull(sensorSpan(null, a))
        assertNull(sensorSpan(a, a.copy(timeMs = 115 * MINUTE_MS)))
        assertEquals(SensorSpan(100, 115, 200), sensorSpan(a, SensorReading(115 * MINUTE_MS, 5_200, 7, 0)))
        assertEquals(SensorSpan(110, 130, 60), sensorSpan(a, SensorReading(130 * MINUTE_MS, 60, 8, 110 * MINUTE_MS)))
        // More steps after the reboot than before it is still a reboot.
        assertEquals(9_000, sensorSpan(a, SensorReading(900 * MINUTE_MS, 9_000, 8, 110 * MINUTE_MS))!!.steps)
    }

    @Test fun `a long sensor span is always handled as a whole`() {
        assertEquals(600 * MINUTE_MS, coverSpans(960 * MINUTE_MS, 615)) // starts at the full hour before it
        assertEquals(960 * MINUTE_MS, coverSpans(960 * MINUTE_MS, null))
        assertEquals(960 * MINUTE_MS, coverSpans(960 * MINUTE_MS, 1_000))
    }

    @Test fun `finds walks without a session`() {
        val morning = (600L..611L).filter { it != 605L }.map { MinuteSteps(it, 100, 80.0) } // one minute at a crossing
        val errands = listOf(MinuteSteps(700, 90), MinuteSteps(701, 80), MinuteSteps(720, 15))
        val walk = findWalks(morning + errands, 170).single()
        assertEquals(FoundWalk(600 * MINUTE_MS, 612 * MINUTE_MS, 1_100, 880.0, 80.0 / 60), walk)
        assertEquals(80.0 / 60, walkingSpeed(morning, 170)!!, 0.001)
        assertNull(walkingSpeed(listOf(MinuteSteps(1, 10)), 170))
    }

    @Test fun `sync covers whole hours, overlaps, and stays within what the recorder keeps`() {
        val now = 1_000_000 * HOUR_MS + 25 * MINUTE_MS
        val normal = syncRange(now - 10 * MINUTE_MS, now)
        assertEquals(999_994 * HOUR_MS, normal.first); assertEquals(1_000_001 * HOUR_MS, normal.last)
        val first = syncRange(null, now)
        assertEquals(0, first.first % HOUR_MS); assertTrue(first.first >= now - 240 * HOUR_MS)
        assertTrue(syncRange(now + 90 * HOUR_MS, now).first < now) // clock was moved back
    }
}

class LiveStepsTest {
    private val minute = MINUTE_MS

    /** Measured on a HONOR phone: 100 to 110 steps walked, sensor +120, recorder +109. */
    @Test fun `a real walk settles on the recorder's number`() {
        val live = LiveSteps()
        assertEquals(87, live.update(87, SensorDay(16_208, 87.0), 16_208, 0))
        assertEquals(97, live.update(87, SensorDay(16_208, 87.0), 16_218, 10 * minute)) // immediate while walking
        live.update(110, SensorDay(16_249, 128.0), 16_300, 11 * minute)
        live.update(196, SensorDay(16_328, 207.0), 16_328, 12 * minute)
        assertEquals(196, live.update(196, SensorDay(16_328, 207.0), 16_328, 14 * minute))
        // The next walk uses what was learned: 20 raw steps are shown as 19.
        assertEquals(215, live.update(196, SensorDay(16_328, 207.0), 16_348, 20 * minute))
    }

    @Test fun `ten steps are never shown as twenty when the recorder delivers them`() {
        val live = LiveSteps()
        live.update(100, SensorDay(5_000, 100.0), 5_000, 0)
        assertEquals(110, live.update(100, SensorDay(5_000, 100.0), 5_010, 5 * minute))
        assertEquals(110, live.update(110, SensorDay(5_010, 110.0), 5_010, 6 * minute))
    }

    @Test fun `opening the app after a walk with it closed counts the walk once`() {
        // Saved in the background already: the sensor's last reading is from before the walk.
        val saved = LiveSteps()
        assertEquals(290, saved.update(290, SensorDay(5_000, 100.0), null, 0))
        assertEquals(290, saved.update(290, SensorDay(5_000, 100.0), 5_200, 100))
        assertEquals(290, saved.update(290, SensorDay(5_200, 300.0), 5_200, 3 * minute))
        // Not saved yet: the recorder's number arrives a moment after opening.
        val unsaved = LiveSteps()
        assertEquals(100, unsaved.update(100, SensorDay(5_000, 100.0), 5_200, 0))
        assertEquals(290, unsaved.update(290, SensorDay(5_200, 300.0), 5_200, 1_000))
    }

    @Test fun `without a working recorder the sensor is used, and without a sensor the recorder`() {
        val live = LiveSteps()
        live.update(0, SensorDay(5_000, 0.0), 5_000, 0)
        assertEquals(80, live.update(0, SensorDay(5_000, 0.0), 5_080, 5 * minute))
        assertEquals(80, live.update(0, SensorDay(5_080, 80.0), 5_080, 9 * minute))
        assertEquals(70, LiveSteps().update(70, null, 9_000, 0))
        assertEquals(90, LiveSteps().update(90, SensorDay(5_000, 100.0), 3, 0)) // counter restarted
    }
}
