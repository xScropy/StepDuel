package app.stepduel.walk

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.stepduel.MainActivity
import app.stepduel.R
import app.stepduel.StepDuelApp
import app.stepduel.data.WalkRow
import app.stepduel.steps.hasStepPermission
import app.stepduel.steps.strideMeters
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.text.NumberFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun hasLocationPermission(context: Context): Boolean =
    context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** Keeps measuring while the screen is off. The route itself is never stored. */
class WalkService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = application as StepDuelApp
    private val locations by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private var tracker: WalkTracker? = null
    private var startedAt = 0L

    private val onLocation = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            for (l in result.locations) {
                tracker?.onFix(Fix(l.elapsedRealtimeNanos / 1_000_000, l.latitude, l.longitude, l.accuracy))
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val now = SystemClock.elapsedRealtime()
        when (intent?.action) {
            START -> if (tracker == null) begin()
            PAUSE -> { tracker?.pause(now); publish() }
            RESUME -> { tracker?.resume(now); publish() }
            STOP -> finish()
        }
        if (intent == null) stopSelf()
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission", "InlinedApi") // checked by hasLocationPermission
    private fun begin() {
        var type = 0
        if (Build.VERSION.SDK_INT >= 34 && hasStepPermission(this)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
        if (Build.VERSION.SDK_INT >= 29 && hasLocationPermission(this)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        startedAt = System.currentTimeMillis()
        mutableState.value = WalkState(true, 0, 0.0, 0, null, false)
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), type)
        scope.launch {
            val height = app.settings.settings.first().heightCm
            val walk = WalkTracker(strideMeters(height)).also { tracker = it }
            walk.resume(SystemClock.elapsedRealtime())
            if (hasLocationPermission(this@WalkService)) {
                val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2_000).build()
                locations.requestLocationUpdates(request, onLocation, Looper.getMainLooper())
            }
            launch { app.liveSensor.counter.collect { walk.onCounter(it, SystemClock.elapsedRealtime()) } }
            var ticks = 0
            while (true) { publish(notify = ticks++ % 5 == 0); delay(1_000) }
        }
    }

    private fun publish(notify: Boolean = true) {
        mutableState.value = tracker?.snapshot(SystemClock.elapsedRealtime()) ?: return
        if (notify) getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())
    }

    private fun finish() {
        val walk = tracker ?: return stopSelf()
        val now = SystemClock.elapsedRealtime()
        walk.pause(now)
        val end = walk.snapshot(now)
        tracker = null
        locations.removeLocationUpdates(onLocation)
        scope.launch {
            withContext(NonCancellable) {
                if (end.steps > 0 || end.meters > 0) app.database.walks().insert(
                    WalkRow(0, startedAt, end.activeMs, end.meters, end.steps, walk.fastestKmMs(), end.estimated),
                )
            }
            ServiceCompat.stopForeground(this@WalkService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        locations.removeLocationUpdates(onLocation)
        scope.cancel()
        mutableState.value = null
        super.onDestroy()
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.walk_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val state = mutableState.value
        val km = NumberFormat.getNumberInstance(resources.configuration.locales[0])
            .apply { minimumFractionDigits = 2; maximumFractionDigits = 2 }.format((state?.meters ?: 0.0) / 1000)
        val running = state?.running != false
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_walk)
            .setContentTitle(getString(if (running) R.string.walk_running else R.string.walk_paused))
            .setContentText(getString(R.string.km, km))
            .setUsesChronometer(running).setShowWhen(running)
            .setWhen(System.currentTimeMillis() - (state?.activeMs ?: 0))
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(if (running) R.string.pause else R.string.resume), action(if (running) PAUSE else RESUME))
            .addAction(0, getString(R.string.finish), action(STOP))
            .build()
    }

    private fun action(name: String) = PendingIntent.getService(
        this, name.hashCode(), Intent(this, WalkService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val START = "start"
        const val PAUSE = "pause"
        const val RESUME = "resume"
        const val STOP = "stop"
        private const val CHANNEL = "walk"
        private const val NOTIFICATION_ID = 1

        private val mutableState = MutableStateFlow<WalkState?>(null)
        /** The walk in progress, or null. */
        val state: StateFlow<WalkState?> = mutableState

        fun send(context: Context, action: String) {
            val intent = Intent(context, WalkService::class.java).setAction(action)
            if (action == START) ContextCompat.startForegroundService(context, intent) else context.startService(intent)
        }
    }
}
