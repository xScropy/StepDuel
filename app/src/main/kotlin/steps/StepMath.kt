package app.stepduel.steps

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** A minute counts as active at an easy walking rhythm or faster. */
const val ACTIVE_STEPS_PER_MINUTE = 60

fun strideMeters(heightCm: Int): Double = heightCm * 0.414 / 100

data class Totals(val steps: Int, val meters: Double, val activeMinutes: Int)

fun totals(minutes: List<MinuteSteps>, heightCm: Int): Totals = Totals(
    steps = minutes.sumOf { it.steps },
    meters = minutes.sumOf { it.meters ?: (it.steps * strideMeters(heightCm)) },
    activeMinutes = minutes.count { it.steps >= ACTIVE_STEPS_PER_MINUTE },
)

fun dayStartMs(day: LocalDate, zone: ZoneId): Long = day.atStartOfDay(zone).toInstant().toEpochMilli()

fun stepsByDay(minutes: List<MinuteSteps>, zone: ZoneId): Map<LocalDate, Int> =
    minutes.groupBy { Instant.ofEpochMilli(it.minute * MINUTE_MS).atZone(zone).toLocalDate() }
        .mapValues { (_, m) -> m.sumOf { it.steps } }

/** Index 0..23 is the hour shown on the clock. */
fun stepsByHour(minutes: List<MinuteSteps>, zone: ZoneId): List<Int> {
    val hours = IntArray(24)
    for (m in minutes) hours[Instant.ofEpochMilli(m.minute * MINUTE_MS).atZone(zone).hour] += m.steps
    return hours.toList()
}

data class PeriodSummary(val total: Int, val dailyAverage: Int, val bestDay: LocalDate?, val bestSteps: Int)

/** Averages over days that were really tracked: not before installation, not after today. */
fun summarize(
    byDay: Map<LocalDate, Int>, start: LocalDate, endExclusive: LocalDate, trackingSince: LocalDate, today: LocalDate,
): PeriodSummary {
    val inPeriod = byDay.filterKeys { it >= start && it < endExclusive }
    val total = inPeriod.values.sum()
    val firstDay = maxOf(start, minOf(trackingSince, inPeriod.keys.minOrNull() ?: trackingSince))
    val lastExclusive = minOf(endExclusive, today.plusDays(1))
    val days = ChronoUnit.DAYS.between(firstDay, lastExclusive).coerceAtLeast(1)
    val best = inPeriod.maxByOrNull { it.value }?.takeIf { it.value > 0 }
    return PeriodSummary(total, Math.round(total.toDouble() / days).toInt(), best?.key, best?.value ?: 0)
}

/** What the phone's own step sensor counted between two readings, in minutes since the epoch (end exclusive). */
data class SensorSpan(val fromMinute: Long, val toMinute: Long, val steps: Int)

/**
 * The recorder is the main source because it knows the exact minute. Where it reports less than half of what the
 * phone's sensor counted over the same span, it wasn't working, and the missing steps are spread over that span.
 */
fun fillGaps(recorded: List<MinuteSteps>, spans: List<SensorSpan>): List<MinuteSteps> {
    val result = recorded.associateBy { it.minute }.toSortedMap()
    for (span in spans) {
        // Includes the minute in which the span ended: its steps may belong to this span. Missing a few is better than
        // counting any twice.
        val known = recorded.sumOf { if (it.minute in span.fromMinute..span.toMinute) it.steps else 0 }
        val missing = span.steps - known
        if (missing <= maxOf(50, span.steps / 2)) continue // sensors overcount, so only a real outage is filled
        val length = (span.toMinute - span.fromMinute).coerceAtLeast(1)
        for (i in 0 until length) {
            // Rounding this way always adds up to exactly the missing number.
            val extra = (missing * (i + 1) / length - missing * i / length).toInt()
            if (extra == 0) continue
            val minute = span.fromMinute + i
            val old = result[minute]
            val meters = old?.meters?.let { m -> if (old.steps > 0) m * (old.steps + extra) / old.steps else null }
            result[minute] = MinuteSteps(minute, (old?.steps ?: 0) + extra, meters)
        }
    }
    return result.values.toList()
}

/**
 * Combines history with a fresh reading of the same period. The fresh reading normally replaces the period as a whole,
 * which also corrects numbers that were too high and steps that moved across an hour. If more than half is missing, the
 * recorder's data expired or was cleared: then hours before its first record keep whatever counted more.
 */
fun mergeMinutes(stored: List<MinuteSteps>, recorded: List<MinuteSteps>, spans: List<SensorSpan> = emptyList()): List<MinuteSteps> {
    fun total(m: List<MinuteSteps>?) = m.orEmpty().sumOf { it.steps }
    val fresh = fillGaps(recorded, spans)
    if (recorded.isNotEmpty() && total(fresh) * 2 >= total(stored)) return fresh
    val trustedFrom = recorded.minOfOrNull { it.minute / 60 } ?: Long.MAX_VALUE
    val old = stored.groupBy { it.minute / 60 }
    val new = fresh.groupBy { it.minute / 60 }
    return (old.keys + new.keys).sorted().flatMap { h ->
        (if (h >= trustedFrom || total(new[h]) >= total(old[h])) new[h] else old[h]).orEmpty()
    }
}

/** A walk found in the all-day record. Nobody has to press start. */
data class FoundWalk(val startMs: Long, val endMs: Long, val steps: Int, val meters: Double, val speedMps: Double)

private const val WALK_MIN_MINUTES = 5
private const val WALK_MAX_PAUSE = 2

fun findWalks(minutes: List<MinuteSteps>, heightCm: Int): List<FoundWalk> {
    val groups = mutableListOf<MutableList<MinuteSteps>>()
    for (m in minutes.filter { it.steps >= ACTIVE_STEPS_PER_MINUTE }.sortedBy { it.minute }) {
        val last = groups.lastOrNull()?.last()
        if (last != null && m.minute - last.minute <= WALK_MAX_PAUSE + 1) groups.last() += m else groups += mutableListOf(m)
    }
    return groups.filter { it.size >= WALK_MIN_MINUTES }.map { g ->
        val t = totals(g, heightCm)
        FoundWalk(g.first().minute * MINUTE_MS, (g.last().minute + 1) * MINUTE_MS, t.steps, t.meters, t.meters / (g.size * 60))
    }
}

/** Average speed while actually walking, so sitting time doesn't slow it down. */
fun walkingSpeed(minutes: List<MinuteSteps>, heightCm: Int): Double? =
    minutes.filter { it.steps >= ACTIVE_STEPS_PER_MINUTE }.takeIf { it.isNotEmpty() }
        ?.let { totals(it, heightCm).meters / (it.size * 60) }

/** Today according to the phone's sensor: [steps] up to the reading at which its counter showed [counter]. */
data class SensorDay(val counter: Long, val steps: Double)

/**
 * Today's on-screen number. The recorder filters out movements that aren't steps, so it is the reference, but it is
 * about a minute late. A phone's raw sensor is immediate and can count too many: 120 for a walk of 100 to 110 on a real
 * phone, where the recorder said 109. So the sensor only drives the number while walking. Once the phone has been still
 * long enough for the recorder to catch up, its number is shown.
 */
class LiveSteps {
    private var settledRecorded = 0
    private var settledSensor = 0.0
    private var lastSensor: Double? = null
    private var lastMoveMs = 0L

    fun update(recorded: Int, sensor: SensorDay?, counterNow: Long?, nowMs: Long): Int {
        // Until the sensor answers, its last reading can be hours old and must not be compared with the recorder.
        if (sensor == null || counterNow == null) return recorded
        val total = sensor.steps + (counterNow - sensor.counter).coerceAtLeast(0)
        val before = lastSensor
        lastSensor = total
        if (before == null) { settle(recorded, total); lastMoveMs = nowMs } else if (total > before) lastMoveMs = nowMs
        // Far fewer steps than the sensor means the recorder isn't working, so there is nothing to wait for.
        val recorderWorks = recorded * 2 >= total
        if (recorderWorks && nowMs - lastMoveMs >= RECORDER_CATCH_UP_MS) settle(recorded, total)
        if (!recorderWorks && nowMs - lastMoveMs >= RECORDER_CATCH_UP_MS) return maxOf(recorded, total.roundToInt())
        // How much this phone's sensor overcounts, learned from the steps both have seen today.
        val ratio = if (settledSensor >= 100) (settledRecorded / settledSensor).coerceIn(0.75, 1.0) else 1.0
        return maxOf(recorded, (settledRecorded + (total - settledSensor) * ratio).roundToInt())
    }

    private fun settle(recorded: Int, total: Double) { settledRecorded = recorded; settledSensor = total }
}

private const val RECORDER_CATCH_UP_MS = 2 * MINUTE_MS
