package app.stepduel.challenges

import app.stepduel.data.SettingsStore
import app.stepduel.friends.SocialRepository
import app.stepduel.steps.MINUTE_MS
import app.stepduel.steps.StepRepository
import app.stepduel.steps.strideMeters
import kotlinx.coroutines.flow.first

/** Measures my steps for each running challenge and publishes only what changed. */
class ChallengeSync(
    private val social: SocialRepository, private val steps: StepRepository, private val settings: SettingsStore,
) {
    suspend fun push(me: String, challenges: List<Challenge>, minGapMs: Long, nowMs: Long = System.currentTimeMillis()) {
        // Only steps already copied from the recorder are known, so that is the honest "synced" time.
        val knownMs = settings.settings.first().lastSyncMs ?: return
        val stride = strideMeters(settings.settings.first().heightCm)
        for (c in challenges) {
            val old = c.progressOf(me)
            if (me !in c.accepted || nowMs < c.startMs || nowMs >= c.endMs + GRACE_MS) continue
            if (old.syncedMs >= c.endMs + SETTLE_MARGIN_MS) continue // everything is already reported
            val minutes = steps.observe(c.startMs, c.endMs + MINUTE_MS).first()
            val fresh = measure(c, minutes, stride, old, knownMs)
            val finishing = knownMs >= c.endMs + SETTLE_MARGIN_MS || fresh.reachedAtMs != old.reachedAtMs
            // A rival waiting for a race result needs my newer sync time even if I did not move.
            val awaited = c.accepted.mapNotNull { c.progressOf(it).reachedAtMs }.minOrNull()
                ?.let { old.syncedMs < it + SETTLE_MARGIN_MS && fresh.syncedMs >= it + SETTLE_MARGIN_MS } ?: false
            val due = fresh.value != old.value && fresh.syncedMs - old.syncedMs >= minGapMs
            if (finishing || awaited || due) social.publish(c.id, fresh)
        }
    }
}
