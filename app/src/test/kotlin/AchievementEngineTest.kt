package app.stepduel.achievements

import app.stepduel.friends.friendshipId
import app.stepduel.friends.newFriendCode
import app.stepduel.friends.parseFriendCode
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AchievementEngineTest {
    private val today = LocalDate.of(2026, 12, 22)
    private fun unlocked(s: Stats, had: Set<String> = emptySet()) = evaluate(s, had).filter { it.unlocked }.map { it.achievement.id }.toSet()

    @Test fun `unlocks exactly at the target`() {
        assertTrue(unlocked(Stats(bestDay = 9_999)) == setOf("day_5k"))
        assertTrue(unlocked(Stats(bestDay = 10_000)) == setOf("day_5k", "day_10k"))
        assertFalse("km_10min" in unlocked(Stats(fastestKmMs = 600_000))); assertTrue("km_10min" in unlocked(Stats(fastestKmMs = 599_999)))
    }

    @Test fun `earned achievements are kept`() = assertEquals(setOf("streak_7"), unlocked(Stats(), setOf("streak_7")))

    @Test fun `streak survives until today is over`() {
        val days = (1L..3L).associate { today.minusDays(it) to 8_000 }
        assertEquals(3, currentStreak(days + (today to 100), 8_000, today))
        assertEquals(4, currentStreak(days + (today to 8_000), 8_000, today))
        assertEquals(0, currentStreak(days - today.minusDays(1), 8_000, today))
        assertEquals(2, bestStreak(days - today.minusDays(3) + (today.minusDays(9) to 9_000), 8_000))
    }

    @Test fun `ids are unique`() = assertEquals(achievements.size, achievements.map { it.id }.toSet().size)

    @Test fun `friend codes survive typing and never contain lookalikes`() {
        repeat(200) { val c = newFriendCode(); assertEquals(c, parseFriendCode(" ${c.lowercase().chunked(3).joinToString("-")} ")) }
        assertNull(parseFriendCode("ABC12")); assertNull(parseFriendCode("ABCDE0"))
        assertEquals(friendshipId("x", "a"), friendshipId("a", "x"))
    }
}
