package app.stepduel.challenges

import app.stepduel.steps.HOUR_MS
import app.stepduel.steps.MINUTE_MS
import app.stepduel.steps.MinuteSteps
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

enum class Kind { DUEL, RACE }
enum class Metric { STEPS, METERS }

/** [syncedMs]: this player's steps are known up to this moment. */
data class Progress(val value: Int = 0, val reachedAtMs: Long? = null, val syncedMs: Long = 0)

data class Challenge(
    val id: String, val kind: Kind, val metric: Metric, val target: Int?, val startMs: Long, val endMs: Long,
    val creator: String, val players: List<String>, val names: Map<String, String>,
    val accepted: Set<String>, val declined: Set<String> = emptySet(), val progress: Map<String, Progress> = emptyMap(),
) {
    fun progressOf(uid: String) = progress[uid] ?: Progress()
}

sealed interface Outcome {
    data object Invited : Outcome
    data object Upcoming : Outcome
    data object Live : Outcome
    /** Over, but a phone still has to report its last steps. */
    data object Settling : Outcome
    data class Won(val uid: String) : Outcome
    data class Draw(val uids: Set<String>) : Outcome
    data object NoWinner : Outcome
    data object NotPlayed : Outcome
}

val Outcome.finished get() = this is Outcome.Won || this is Outcome.Draw || this == Outcome.NoWinner || this == Outcome.NotPlayed

/** The recorder can deliver steps a few minutes late, so a total only counts as complete after this margin. */
const val SETTLE_MARGIN_MS = 15 * MINUTE_MS
const val GRACE_MS = 24 * HOUR_MS

/** Every phone runs this same function on the same data, so all players see the same result. */
fun outcome(c: Challenge, nowMs: Long): Outcome {
    val active = c.accepted
    if (active.size < 2) {
        val nobodyLeft = c.players.all { it in c.accepted || it in c.declined }
        return if (nobodyLeft || nowMs >= c.endMs) Outcome.NotPlayed else Outcome.Invited
    }
    if (nowMs < c.startMs) return Outcome.Upcoming
    val graceOver = nowMs >= c.endMs + GRACE_MS
    fun knownThrough(ms: Long) = active.all { c.progressOf(it).syncedMs >= ms + SETTLE_MARGIN_MS }

    if (c.kind == Kind.RACE) {
        val first = active.mapNotNull { c.progressOf(it).reachedAtMs }.minOrNull()
        if (first != null) {
            if (!graceOver && !knownThrough(first)) return Outcome.Settling
            return winner(active.filter { c.progressOf(it).reachedAtMs == first }.toSet())
        }
        if (nowMs < c.endMs) return Outcome.Live
        return if (graceOver || knownThrough(c.endMs)) Outcome.NoWinner else Outcome.Settling
    }
    if (nowMs < c.endMs) return Outcome.Live
    if (!graceOver && !knownThrough(c.endMs)) return Outcome.Settling
    val best = active.maxOf { c.progressOf(it).value }
    return if (best == 0) Outcome.NoWinner else winner(active.filter { c.progressOf(it).value == best }.toSet())
}

private fun winner(uids: Set<String>) = if (uids.size == 1) Outcome.Won(uids.single()) else Outcome.Draw(uids)

/** Players in order: finishers of a race by time, then everyone else by value. */
fun standings(c: Challenge): List<String> = c.accepted.sortedWith(
    compareBy<String> { c.progressOf(it).reachedAtMs ?: Long.MAX_VALUE }
        .thenByDescending { c.progressOf(it).value }.thenBy { it },
)

/** The sole leader, or null for a tie or an empty score. */
fun leader(c: Challenge): String? {
    val order = standings(c)
    val first = order.firstOrNull() ?: return null
    val p = c.progressOf(first)
    if (p.value == 0) return null
    val next = order.getOrNull(1)?.let(c::progressOf) ?: return first
    return first.takeIf { p.value != next.value || p.reachedAtMs != next.reachedAtMs }
}

/** Measures one player's steps for exactly the challenge window. [previous] keeps published numbers from falling. */
fun measure(c: Challenge, minutes: List<MinuteSteps>, strideM: Double, previous: Progress, nowMs: Long): Progress {
    var sum = 0.0
    var reached = previous.reachedAtMs
    for (m in minutes.sortedBy { it.minute }) {
        val start = m.minute * MINUTE_MS
        if (start < c.startMs || start >= c.endMs) continue
        sum += if (c.metric == Metric.STEPS) m.steps.toDouble() else m.meters ?: (m.steps * strideM)
        if (reached == null && c.target != null && sum >= c.target) reached = minOf(start + MINUTE_MS, c.endMs, nowMs)
    }
    return Progress(maxOf(sum.toInt(), previous.value), reached, maxOf(nowMs, previous.syncedMs))
}

enum class Length(val days: Long) { DAY(1), WEEKEND(2), WEEK(7), TWO_WEEKS(14), MONTH(30) }

/** Challenge times in full minutes. Weekend starts on [weekendStart], or right now if it already began. */
fun window(length: Length, startTomorrow: Boolean, now: ZonedDateTime, weekendStart: DayOfWeek): LongRange {
    val soon = now.withSecond(0).withNano(0).plusMinutes(1)
    fun midnight(d: LocalDate) = d.atStartOfDay(now.zone)
    if (length == Length.WEEKEND) {
        val today = now.toLocalDate()
        val began = today.with(TemporalAdjusters.previousOrSame(weekendStart))
        val inside = today < began.plusDays(2)
        val first = if (inside) began else today.with(TemporalAdjusters.next(weekendStart))
        return (if (inside) soon else midnight(first)).ms()..midnight(first.plusDays(2)).ms()
    }
    val start = if (startTomorrow) midnight(now.toLocalDate().plusDays(1)) else soon
    return start.ms()..start.plusDays(length.days).ms()
}

private fun ZonedDateTime.ms() = toInstant().toEpochMilli()

data class Record(val wins: Int, val losses: Int, val draws: Int)

/** Finished duels between the two of us. */
fun recordAgainst(friend: String, me: String, challenges: List<Challenge>, nowMs: Long): Record {
    val results = challenges.filter { it.kind == Kind.DUEL && me in it.accepted && friend in it.accepted }.map { outcome(it, nowMs) }
    return Record(
        results.count { it == Outcome.Won(me) }, results.count { it == Outcome.Won(friend) }, results.count { it is Outcome.Draw },
    )
}

data class WinStats(val wins: Int, val bestStreak: Int, val raceWins: Int)

fun winStats(me: String, challenges: List<Challenge>, nowMs: Long): WinStats {
    var streak = 0; var best = 0; var wins = 0; var races = 0
    for (c in challenges.filter { me in it.accepted }.sortedWith(compareBy({ it.endMs }, { it.id }))) {
        when (val o = outcome(c, nowMs)) {
            is Outcome.Won -> if (o.uid == me) {
                wins++; streak++; best = maxOf(best, streak); if (c.kind == Kind.RACE) races++
            } else streak = 0
            is Outcome.Draw -> streak = 0
            else -> Unit
        }
    }
    return WinStats(wins, best, races)
}
