package app.stepduel.walk

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class Fix(val timeMs: Long, val lat: Double, val lon: Double, val accuracyM: Float)

data class WalkState(
    val running: Boolean, val activeMs: Long, val meters: Double, val steps: Int,
    /** Null until there is enough movement to measure. */
    val speedMps: Double?,
    /** True when a noticeable part of the distance came from step length instead of GPS. */
    val estimated: Boolean,
)

/** Seconds per kilometre, or null when standing still. */
fun paceSeconds(speedMps: Double?): Int? = speedMps?.takeIf { it >= 0.4 }?.let { (1000 / it).toInt() }

/** Turns raw GPS fixes and step counts into distance, speed and pace. All times share one monotonic clock. */
class WalkTracker(private val strideM: Double) {
    private data class Sample(val activeMs: Long, val meters: Double)

    private var resumedAt: Long? = null
    private var activeBefore = 0L
    private var meters = 0.0
    private var estimatedMeters = 0.0
    private var steps = 0
    private var anchor: Fix? = null
    private var lastGoodFixMs: Long? = null
    private var lastCounter: Long? = null
    private val samples = mutableListOf(Sample(0, 0.0))

    fun resume(nowMs: Long) { if (resumedAt == null) resumedAt = nowMs }

    fun pause(nowMs: Long) {
        activeBefore = activeMs(nowMs)
        resumedAt = null
        anchor = null // movement during a pause must not count
        lastGoodFixMs = null
    }

    fun onFix(fix: Fix) {
        if (resumedAt == null || fix.accuracyM > MAX_ACCURACY_M) return
        lastGoodFixMs = fix.timeMs
        val from = anchor ?: run { anchor = fix; return }
        val seconds = (fix.timeMs - from.timeMs) / 1000.0
        if (seconds <= 0) return
        val moved = distanceMeters(from, fix)
        if (moved / seconds > MAX_SPEED_MPS) { anchor = fix; return } // GPS jump
        // Smaller moves are GPS noise. The anchor stays, so slow walking still adds up.
        if (moved < maxOf(3.0, fix.accuracyM * 0.5)) return
        anchor = fix
        add(moved, fix.timeMs)
    }

    /** [counter] is the phone's running step total since boot. */
    fun onCounter(counter: Long, nowMs: Long) {
        val taken = (counter - (lastCounter ?: counter)).coerceAtLeast(0).toInt()
        lastCounter = counter
        if (resumedAt == null || taken == 0) return
        steps += taken
        val gpsAge = lastGoodFixMs?.let { nowMs - it }
        if (gpsAge == null || gpsAge > GPS_LOST_MS) {
            anchor = null // so returning GPS does not measure the same ground again
            estimatedMeters += taken * strideM
            add(taken * strideM, nowMs)
        }
    }

    fun snapshot(nowMs: Long): WalkState {
        val active = activeMs(nowMs)
        return WalkState(
            resumedAt != null, active, meters, steps,
            if (resumedAt != null) recentSpeed(active) else null,
            estimatedMeters > meters * 0.1 && estimatedMeters > 0,
        )
    }

    /** Fastest kilometre of the walk in milliseconds, or null if it was shorter than 1 km. */
    fun fastestKmMs(): Long? {
        var best: Long? = null
        var start = 0
        for (end in samples.indices) {
            while (start + 1 < end && samples[end].meters - samples[start + 1].meters >= 1000) start++
            val covered = samples[end].meters - samples[start].meters
            if (covered < 1000) continue
            val scaled = ((samples[end].activeMs - samples[start].activeMs) * 1000 / covered).toLong()
            if (best == null || scaled < best) best = scaled
        }
        return best
    }

    private fun add(distance: Double, nowMs: Long) {
        meters += distance
        samples += Sample(activeMs(nowMs), meters)
    }

    private fun activeMs(nowMs: Long) = activeBefore + (resumedAt?.let { (nowMs - it).coerceAtLeast(0) } ?: 0)

    private fun recentSpeed(activeNow: Long): Double? {
        if (activeNow < 5_000) return null
        val from = samples.lastOrNull { it.activeMs <= activeNow - WINDOW_MS } ?: samples.first()
        // Interpolating keeps the reading steady when updates arrive unevenly.
        val windowStart = maxOf(from.activeMs, activeNow - WINDOW_MS)
        val next = samples.firstOrNull { it.activeMs > windowStart }
        val startMeters = if (next == null) meters else {
            val part = (windowStart - from.activeMs).toDouble() / (next.activeMs - from.activeMs)
            from.meters + (next.meters - from.meters) * part.coerceIn(0.0, 1.0)
        }
        val seconds = (activeNow - windowStart) / 1000.0
        return if (seconds > 0) (meters - startMeters) / seconds else null
    }

    private companion object {
        const val MAX_ACCURACY_M = 25f
        const val MAX_SPEED_MPS = 12.0
        const val GPS_LOST_MS = 10_000L
        const val WINDOW_MS = 15_000L
    }
}

fun distanceMeters(a: Fix, b: Fix): Double {
    val lat = Math.toRadians(b.lat - a.lat)
    val lon = Math.toRadians(b.lon - a.lon)
    val h = sin(lat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(lon / 2).pow(2)
    return 2 * 6_371_000 * asin(sqrt(h))
}
