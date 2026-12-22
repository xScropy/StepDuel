package app.stepduel.steps

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.fitness.FitnessLocal
import com.google.android.gms.fitness.LocalRecordingClient
import com.google.android.gms.fitness.data.LocalDataType
import com.google.android.gms.fitness.data.LocalField
import com.google.android.gms.fitness.request.LocalDataReadRequest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

fun hasStepPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

/** Google's on-device recorder. It counts while the app is closed and keeps 10 days. */
class RecordingApiSource(private val context: Context) : StepSource {
    private val client by lazy { FitnessLocal.getLocalRecordingClient(context) }

    @SuppressLint("MissingPermission") // checked by hasStepPermission
    override suspend fun ensureRecording(): SourceStatus {
        if (!hasStepPermission(context)) return SourceStatus.NEEDS_PERMISSION
        val available = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(
            context, LocalRecordingClient.LOCAL_RECORDING_CLIENT_MIN_VERSION_CODE,
        )
        if (available != ConnectionResult.SUCCESS) return SourceStatus.PLAY_SERVICES_OUTDATED
        return try {
            client.subscribe(LocalDataType.TYPE_STEP_COUNT_DELTA).await()
            // Distance is a bonus: without it the app estimates from stride length.
            quietly("distance subscription") { client.subscribe(LocalDataType.TYPE_DISTANCE_DELTA).await() }
            SourceStatus.READY
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Step recording could not start", e)
            SourceStatus.FAILED
        }
    }

    override suspend fun read(fromMs: Long, toMs: Long): List<MinuteSteps> {
        val steps = readBuckets(LocalDataType.TYPE_STEP_COUNT_DELTA, fromMs, toMs) {
            it.getValue(LocalField.FIELD_STEPS).asInt().toDouble()
        }
        if (steps.isEmpty()) return emptyList()
        val meters = quietly("distance read") {
            readBuckets(LocalDataType.TYPE_DISTANCE_DELTA, fromMs, toMs) {
                it.getValue(LocalField.FIELD_DISTANCE).asFloat().toDouble()
            }
        }.orEmpty()
        return steps.map { (minute, count) -> MinuteSteps(minute, count.toInt(), meters[minute]) }
    }

    private suspend fun readBuckets(
        type: LocalDataType,
        fromMs: Long,
        toMs: Long,
        value: (com.google.android.gms.fitness.data.LocalDataPoint) -> Double,
    ): Map<Long, Double> {
        val out = sortedMapOf<Long, Double>()
        var start = fromMs
        while (start < toMs) { // one day per request keeps each response small
            val end = minOf(start + 24 * HOUR_MS, toMs)
            val request = LocalDataReadRequest.Builder()
                .aggregate(type)
                .bucketByTime(1, TimeUnit.MINUTES)
                .setTimeRange(start, end, TimeUnit.MILLISECONDS)
                .build()
            for (bucket in client.readData(request).await().buckets) {
                val sum = bucket.dataSets.sumOf { set -> set.dataPoints.sumOf(value) }
                if (sum > 0) out.merge(bucket.getStartTime(TimeUnit.MINUTES), sum, Double::plus)
            }
            start = end
        }
        return out
    }

    private suspend fun <T> quietly(what: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.i(TAG, "Unavailable: $what", e); null
    }

    private companion object { const val TAG = "RecordingApiSource" }
}
