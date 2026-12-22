package app.stepduel.challenges

import app.stepduel.steps.HOUR_MS
import app.stepduel.steps.MINUTE_MS
import app.stepduel.steps.MinuteSteps
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChallengeRulesTest {
    private val start = 1_000 * HOUR_MS
    private val end = start + 24 * HOUR_MS
    private val done = end + SETTLE_MARGIN_MS

    private fun duel(a: Progress?, b: Progress?, accepted: Set<String> = setOf("a", "b")) = Challenge(
        "1", Kind.DUEL, Metric.STEPS, null, start, end, "a", listOf("a", "b"), mapOf("a" to "A", "b" to "B"), accepted,
        progress = listOfNotNull(a?.let { "a" to it }, b?.let { "b" to it }).toMap(),
    )
    private fun race(vararg p: Pair<String, Progress>) = Challenge(
        "2", Kind.RACE, Metric.STEPS, 5_000, start, end, "a", p.map { it.first }, emptyMap(), p.map { it.first }.toSet(), progress = p.toMap(),
    )

    @Test fun `most steps wins a duel`() =
        assertEquals(Outcome.Won("b"), outcome(duel(Progress(900, null, done), Progress(901, null, done)), done))

    @Test fun `equal steps is a draw`() =
        assertEquals(Outcome.Draw(setOf("a", "b")), outcome(duel(Progress(900, null, done), Progress(900, null, done)), done))

    @Test fun `duel waits for an offline phone, then settles after a day`() {
        val c = duel(Progress(900, null, done), Progress(100, null, end - HOUR_MS))
        assertEquals(Outcome.Settling, outcome(c, done))
        assertEquals(Outcome.Won("a"), outcome(c, end + GRACE_MS))
    }

    @Test fun `states before and during a duel`() {
        assertEquals(Outcome.Invited, outcome(duel(null, null, setOf("a")), start - 1))
        assertEquals(Outcome.Upcoming, outcome(duel(null, null), start - 1))
        assertEquals(Outcome.Live, outcome(duel(null, null), start))
        assertEquals(Outcome.NotPlayed, outcome(duel(null, null, setOf("a")), end))
        assertEquals(Outcome.NotPlayed, outcome(duel(null, null, setOf("a")).copy(declined = setOf("b")), start - 1))
        assertEquals(Outcome.NoWinner, outcome(duel(null, null), end + GRACE_MS))
    }

    @Test fun `race goes to who arrived first, not who synced first`() {
        val early = start + 5 * HOUR_MS; val late = start + 6 * HOUR_MS
        val onlyLateSynced = race("a" to Progress(6_000, late, late), "b" to Progress(3_000, null, start + 4 * HOUR_MS))
        assertEquals(Outcome.Settling, outcome(onlyLateSynced, late + HOUR_MS))
        val both = race("a" to Progress(6_000, late, late), "b" to Progress(5_100, early, late + HOUR_MS))
        assertEquals(Outcome.Won("b"), outcome(both, late + HOUR_MS))
    }

    @Test fun `race finish in the same minute is a draw`() {
        val t = start + HOUR_MS; val synced = t + SETTLE_MARGIN_MS
        assertEquals(Outcome.Draw(setOf("a", "b")), outcome(race("a" to Progress(5_000, t, synced), "b" to Progress(5_200, t, synced)), synced))
    }

    @Test fun `race nobody finishes has no winner`() =
        assertEquals(Outcome.NoWinner, outcome(race("a" to Progress(4_999, null, done), "b" to Progress(10, null, done)), done))

    @Test fun `measures only the challenge window and finds the finishing minute`() {
        val m = start / MINUTE_MS
        val minutes = listOf(MinuteSteps(m - 1, 4_000), MinuteSteps(m, 3_000), MinuteSteps(m + 9, 2_000), MinuteSteps(m + 10, 50), MinuteSteps(end / MINUTE_MS, 900))
        val p = measure(race("a" to Progress(), "b" to Progress()), minutes, 0.7, Progress(), end)
        assertEquals(Progress(5_050, start + 10 * MINUTE_MS, end), p)
    }

    @Test fun `published numbers never fall and the finish time never moves`() {
        val before = Progress(5_400, start + HOUR_MS, start + 2 * HOUR_MS)
        val p = measure(race("a" to before, "b" to Progress()), emptyList(), 0.7, before, start + HOUR_MS)
        assertEquals(before, p)
    }

    @Test fun `standings and leader`() {
        val c = race("a" to Progress(6_000, start + 2 * HOUR_MS), "b" to Progress(5_000, start + HOUR_MS), "c" to Progress(400))
        assertEquals(listOf("b", "a", "c"), standings(c)); assertEquals("b", leader(c))
        assertNull(leader(duel(Progress(5), Progress(5)))); assertNull(leader(duel(null, null)))
    }

    @Test fun `windows use local midnight, even when the clock changes`() {
        val berlin = ZoneId.of("Europe/Berlin")
        val now = ZonedDateTime.of(2026, 10, 24, 18, 30, 12, 0, berlin)
        val w = window(Length.DAY, true, now, DayOfWeek.SATURDAY)
        assertEquals("2026-10-25T00:00+02:00[Europe/Berlin]", Instant.ofEpochMilli(w.first).atZone(berlin).toString())
        assertEquals(25 * HOUR_MS, w.last - w.first)
        assertEquals(0, window(Length.WEEK, false, now, DayOfWeek.SATURDAY).first % MINUTE_MS)
    }

    @Test fun `weekend follows the country`() {
        val cairo = ZoneId.of("Africa/Cairo")
        fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(cairo).toLocalDate().toString()
        val tuesday = ZonedDateTime.of(2026, 12, 22, 10, 0, 0, 0, cairo)
        val w = window(Length.WEEKEND, false, tuesday, DayOfWeek.FRIDAY)
        assertEquals("2026-12-25", day(w.first)); assertEquals("2026-12-27", day(w.last))
        val saturday = window(Length.WEEKEND, false, tuesday.plusDays(4), DayOfWeek.FRIDAY)
        assertEquals("2026-12-26", day(saturday.first)); assertEquals("2026-12-27", day(saturday.last))
    }

    @Test fun `record and win streak`() {
        fun won(id: String, a: Int, b: Int) = duel(Progress(a, null, done), Progress(b, null, done)).copy(id = id)
        val all = listOf(won("1", 5, 1), won("2", 5, 1), won("3", 1, 5), won("4", 3, 3), won("5", 9, 1))
        assertEquals(Record(3, 1, 1), recordAgainst("b", "a", all, done))
        assertEquals(WinStats(3, 2, 0), winStats("a", all, done))
    }
}
