package app.stepduel.steps

import android.util.Log
import app.stepduel.BuildConfig
import app.stepduel.data.SettingsStore
import app.stepduel.data.StepDao
import app.stepduel.data.toSteps
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapConcat
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class StepRepository(
    private val source: StepSource,
    private val dao: StepDao,
    private val settings: SettingsStore,
    private val sensor: LiveStepSensor,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val syncing = Mutex()

    fun observe(fromMs: Long, toMs: Long): Flow<List<MinuteSteps>> =
        dao.observe(fromMs / MINUTE_MS, toMs / MINUTE_MS).map { rows -> rows.map { it.toSteps() } }

    /** Today's steps, live while collected. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeNow(fromMs: Long, toMs: Long): Flow<Int> = flow { emit(LiveSteps()) }.flatMapConcat { live -> combine(
        observe(fromMs, toMs), dao.observeSensorDay(fromMs / MINUTE_MS, toMs / MINUTE_MS),
        sensor.counter.map<Long, Long?> { it }.onStart { emit(null) },
    ) { minutes, day, counter ->
        val recorded = minutes.sumOf { it.steps }
        live.update(recorded, day, counter, now()).also {
            if (BuildConfig.DEBUG) Log.d("StepCheck", "shown=$it history=$recorded sensorDay=$day counter=$counter")
        }
    } }

    /** Copies new steps from the recorder into the app's permanent history. */
    suspend fun sync(): SourceStatus = syncing.withLock {
        val status = source.ensureRecording()
        if (status == SourceStatus.NEEDS_PERMISSION) return status
        // The phone's own counter backs up the recorder, and stands in for it when it isn't available.
        sensor.readNow()?.let { dao.addReading(it) }
        val nowMs = now()
        val range = syncRange(settings.settings.first().lastSyncMs, nowMs)
        val from = coverSpans(range.first, dao.earliestSpan(range.first / MINUTE_MS))
        val readable = maxOf(from, oldestReadable(nowMs))
        val recorded = if (status == SourceStatus.READY) source.read(readable, nowMs) else emptyList()
        dao.merge(from / MINUTE_MS, range.last / MINUTE_MS, (nowMs - RECORDER_DELAY_MS) / MINUTE_MS, recorded)
        if (BuildConfig.DEBUG) Log.d("StepCheck", "recorder last 24h=" + recorded.sumOf { if (it.minute * MINUTE_MS > nowMs - 24 * HOUR_MS) it.steps else 0 })
        settings.markSynced(nowMs)
        status
    }
}

private const val RECORDER_KEEPS_MS = 10 * 24 * HOUR_MS
private const val RECORDER_DELAY_MS = 5 * MINUTE_MS
private const val OVERLAP_MS = 6 * HOUR_MS

private fun oldestReadable(nowMs: Long) = (nowMs - RECORDER_KEEPS_MS + HOUR_MS) / HOUR_MS * HOUR_MS

/** A sensor span is only usable as a whole, so the period starts early enough to include all of it. */
fun coverSpans(fromMs: Long, earliestSpanMinute: Long?): Long =
    minOf(fromMs, (earliestSpanMinute ?: Long.MAX_VALUE / MINUTE_MS) * MINUTE_MS / HOUR_MS * HOUR_MS)

/** Whole hours to re-read. The overlap picks up steps the recorder delivered late. */
fun syncRange(lastSyncMs: Long?, nowMs: Long): LongRange {
    val from = maxOf(oldestReadable(nowMs), (minOf(lastSyncMs ?: 0, nowMs) - OVERLAP_MS) / HOUR_MS * HOUR_MS)
    return from..((nowMs / HOUR_MS + 1) * HOUR_MS)
}
