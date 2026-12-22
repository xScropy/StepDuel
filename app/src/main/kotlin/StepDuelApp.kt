package app.stepduel

import android.app.Application
import app.stepduel.challenges.ChallengeSync
import app.stepduel.data.SettingsStore
import app.stepduel.data.StepDatabase
import app.stepduel.friends.SocialRepository
import app.stepduel.steps.LiveStepSensor
import app.stepduel.steps.StepRepository
import app.stepduel.steps.createStepSource
import app.stepduel.sync.SyncWorker

class StepDuelApp : Application() {
    val settings by lazy { SettingsStore(this) }
    val database by lazy { StepDatabase.open(this) }
    val steps by lazy { StepRepository(createStepSource(this), database.steps(), settings, liveSensor) }
    val liveSensor by lazy { LiveStepSensor(this) }
    /** Null in builds without a Firebase project. */
    val social by lazy { SocialRepository.create(this) }
    val challengeSync by lazy { social?.let { ChallengeSync(it, steps, settings) } }

    override fun onCreate() {
        super.onCreate()
        SyncWorker.schedule(this)
    }
}
