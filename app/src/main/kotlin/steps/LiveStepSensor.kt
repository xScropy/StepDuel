package app.stepduel.steps

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.provider.Settings
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** The phone's own counter: total steps since the last reboot. Only listened to while on screen. */
class LiveStepSensor(private val context: Context) {
    val counter: Flow<Long> = callbackFlow {
        val manager = context.getSystemService(SensorManager::class.java)
        val sensor = manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) { trySend(event.values[0].toLong()) }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null && hasStepPermission(context)) {
            manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        awaitClose { manager.unregisterListener(listener) }
    }

    /** The counter right now, or null if the phone has no sensor or stays silent. The next reading then covers the gap. */
    suspend fun readNow(): SensorReading? {
        val value = withTimeoutOrNull(3_000) { counter.first() } ?: return null
        val now = System.currentTimeMillis()
        val boots = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
        return SensorReading(now, value, boots, now - SystemClock.elapsedRealtime())
    }
}

data class SensorReading(val timeMs: Long, val counter: Long, val bootCount: Int, val bootedAtMs: Long)

/** Steps between two readings. The counter restarts at zero when the phone does. */
fun sensorSpan(last: SensorReading?, now: SensorReading): SensorSpan? {
    if (last == null) return null
    val rebooted = now.bootCount != last.bootCount || now.counter < last.counter
    val steps = if (rebooted) now.counter else now.counter - last.counter
    val fromMs = if (rebooted) maxOf(last.timeMs, now.bootedAtMs) else last.timeMs
    if (steps <= 0 || now.timeMs <= fromMs) return null
    val from = fromMs / MINUTE_MS
    return SensorSpan(from, maxOf(now.timeMs / MINUTE_MS, from + 1), steps.toInt())
}
