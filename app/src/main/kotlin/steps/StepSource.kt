package app.stepduel.steps

const val MINUTE_MS = 60_000L
const val HOUR_MS = 3_600_000L

/** Steps taken during one minute. [minute] is minutes since the Unix epoch. */
data class MinuteSteps(val minute: Long, val steps: Int, val meters: Double? = null)

enum class SourceStatus { READY, NEEDS_PERMISSION, PLAY_SERVICES_OUTDATED, FAILED }

/** Where steps come from. The rest of the app only knows this interface. */
interface StepSource {
    /** Starts, or confirms, background recording. Safe to call repeatedly. */
    suspend fun ensureRecording(): SourceStatus

    /** Minutes with at least one step in [fromMs, toMs). */
    suspend fun read(fromMs: Long, toMs: Long): List<MinuteSteps>
}
