package app.stepduel.sync

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.stepduel.MainActivity
import app.stepduel.R
import app.stepduel.StepDuelApp
import app.stepduel.challenges.Outcome
import app.stepduel.challenges.leader
import app.stepduel.challenges.outcome
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/** Saves steps, keeps the recorder subscribed (also after a reboot), reports challenge steps and shows news. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app = applicationContext as StepDuelApp

    override suspend fun doWork(): Result {
        val saved = attempt("steps") { app.steps.sync() }
        attempt("challenges") { challenges() }
        return if (saved) Result.success() else Result.retry()
    }

    private suspend fun attempt(what: String, block: suspend () -> Unit): Boolean = try {
        block(); true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.i("SyncWorker", "Could not sync $what", e); false
    }

    private suspend fun challenges() {
        val social = app.social ?: return
        val me = social.meNow()?.uid ?: return
        app.challengeSync?.push(me, social.challengesNow(me), minGapMs = TimeUnit.MINUTES.toMillis(10))
        val all = social.challengesNow(me)
        val now = System.currentTimeMillis()

        val news = mutableMapOf<String, Pair<Int, String>>()
        for (r in social.incomingRequestsNow(me)) news["request:${r.id}"] = R.string.notice_request to r.from.name
        for (c in all) {
            val creator = c.names[c.creator].orEmpty()
            if (me !in c.accepted && me !in c.declined && now < c.endMs) news["invite:${c.id}"] = R.string.notice_invite to creator
            if (me !in c.accepted) continue
            when (val o = outcome(c, now)) {
                is Outcome.Won -> news["end:${c.id}"] =
                    if (o.uid == me) R.string.notice_won to "" else R.string.notice_lost to c.names[o.uid].orEmpty()
                is Outcome.Draw -> news["end:${c.id}"] = R.string.notice_draw to ""
                else -> Unit
            }
        }
        val leaders = all.filter { me in it.accepted && outcome(it, now) == Outcome.Live }
            .mapNotNull { c -> leader(c)?.let { c.id to it } }.toMap()
        val before = app.settings.swapLeaders(leaders)
        val fresh = app.settings.claimNotices(news.keys)
        for (key in fresh) news.getValue(key).let { (text, name) -> show(key, applicationContext.getString(text, name)) }
        for ((id, uid) in leaders) if (before[id] == me && uid != me) {
            show("lead:$id", applicationContext.getString(R.string.notice_overtaken, all.first { it.id == id }.names[uid].orEmpty()))
        }
    }

    @SuppressLint("MissingPermission") // checked first
    private fun show(key: String, text: String) {
        val context = applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("challenges", context.getString(R.string.tab_challenges), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        NotificationManagerCompat.from(context).notify(
            key, 2, NotificationCompat.Builder(context, "challenges").setSmallIcon(R.drawable.ic_trophy)
                .setContentTitle(context.getString(R.string.app_name)).setContentText(text)
                .setAutoCancel(true).setContentIntent(open).build(),
        )
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "step-sync", ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).build(),
            )
        }
    }
}
