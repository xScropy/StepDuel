package app.stepduel.achievements

import java.time.LocalDate

enum class Measure { BEST_DAY, STREAK, LIFETIME_STEPS, LIFETIME_KM, WINS, WIN_STREAK, RACE_WINS, FAST_KM }

data class Achievement(val id: String, val measure: Measure, val target: Int)

val achievements = listOf(
    Achievement("first_win", Measure.WINS, 1), Achievement("wins_5", Measure.WINS, 5),
    Achievement("win_streak_3", Measure.WIN_STREAK, 3), Achievement("race_win", Measure.RACE_WINS, 1),
    Achievement("day_5k", Measure.BEST_DAY, 5_000), Achievement("day_10k", Measure.BEST_DAY, 10_000),
    Achievement("day_20k", Measure.BEST_DAY, 20_000),
    Achievement("streak_3", Measure.STREAK, 3), Achievement("streak_7", Measure.STREAK, 7),
    Achievement("streak_30", Measure.STREAK, 30),
    Achievement("steps_100k", Measure.LIFETIME_STEPS, 100_000), Achievement("steps_1m", Measure.LIFETIME_STEPS, 1_000_000),
    Achievement("km_42", Measure.LIFETIME_KM, 42), Achievement("km_500", Measure.LIFETIME_KM, 500),
    Achievement("km_10min", Measure.FAST_KM, 10),
)

/** Every number here only grows, except [fastestKmMs], where lower is better. */
data class Stats(
    val bestDay: Int = 0, val bestStreak: Int = 0, val lifetimeSteps: Long = 0, val lifetimeMeters: Double = 0.0,
    val wins: Int = 0, val bestWinStreak: Int = 0, val raceWins: Int = 0, val fastestKmMs: Long? = null,
)

data class AchievementState(val achievement: Achievement, val current: Int, val unlocked: Boolean) {
    val fraction: Float get() = if (unlocked) 1f else (current.toFloat() / achievement.target).coerceIn(0f, 0.99f)
}

fun evaluate(stats: Stats, alreadyUnlocked: Set<String>): List<AchievementState> = achievements.map { a ->
    val current = when (a.measure) {
        Measure.BEST_DAY -> stats.bestDay
        Measure.STREAK -> stats.bestStreak
        Measure.LIFETIME_STEPS -> stats.lifetimeSteps.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        Measure.LIFETIME_KM -> (stats.lifetimeMeters / 1000).toInt()
        Measure.WINS -> stats.wins
        Measure.WIN_STREAK -> stats.bestWinStreak
        Measure.RACE_WINS -> stats.raceWins
        Measure.FAST_KM -> 0
    }
    val reached = if (a.measure == Measure.FAST_KM) {
        stats.fastestKmMs != null && stats.fastestKmMs < a.target * 60_000L
    } else current >= a.target
    AchievementState(a, current, reached || a.id in alreadyUnlocked)
}

/** Days in a row that reached the goal, ending today, or yesterday while today is still in progress. */
fun currentStreak(byDay: Map<LocalDate, Int>, goal: Int, today: LocalDate): Int {
    fun hit(d: LocalDate) = (byDay[d] ?: 0) >= goal
    var day = if (hit(today)) today else today.minusDays(1)
    var count = 0
    while (hit(day)) { count++; day = day.minusDays(1) }
    return count
}

fun bestStreak(byDay: Map<LocalDate, Int>, goal: Int): Int {
    var best = 0; var run = 0; var previous: LocalDate? = null
    for (day in byDay.filterValues { it >= goal }.keys.sorted()) {
        run = if (previous?.plusDays(1) == day) run + 1 else 1
        best = maxOf(best, run); previous = day
    }
    return best
}
