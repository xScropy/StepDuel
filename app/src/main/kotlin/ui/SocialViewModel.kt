package app.stepduel.ui

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.stepduel.R
import app.stepduel.StepDuelApp
import app.stepduel.achievements.AchievementState
import app.stepduel.achievements.Stats
import app.stepduel.achievements.bestStreak
import app.stepduel.achievements.evaluate
import app.stepduel.challenges.Challenge
import app.stepduel.challenges.Kind
import app.stepduel.challenges.Metric
import app.stepduel.challenges.WinStats
import app.stepduel.challenges.winStats
import app.stepduel.friends.AddResult
import app.stepduel.friends.Friend
import app.stepduel.friends.FriendRequest
import app.stepduel.friends.Me
import app.stepduel.friends.SocialRepository
import app.stepduel.friends.parseFriendCode
import app.stepduel.steps.strideMeters
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SocialState(
    /** False when this build has no Firebase project. */
    val available: Boolean, val loading: Boolean = false, val me: Me? = null, val code: String? = null,
    val friends: List<Friend> = emptyList(), val requests: List<FriendRequest> = emptyList(),
    val challenges: List<Challenge> = emptyList(), val nowMs: Long = System.currentTimeMillis(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class SocialViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StepDuelApp
    private val social: SocialRepository? = app.social
    val busy = MutableStateFlow(false)
    private val messageChannel = Channel<Int>(Channel.BUFFERED)
    val messages: Flow<Int> = messageChannel.receiveAsFlow()
    private val unlockedChannel = Channel<String>(Channel.BUFFERED)
    /** Ids of achievements earned while the app is open. */
    val unlocked: Flow<String> = unlockedChannel.receiveAsFlow()

    private val clock = flow { while (true) { emit(System.currentTimeMillis()); delay(20_000) } }

    val state = if (social == null) MutableStateFlow(SocialState(false)) else social.me.flatMapLatest { me ->
        if (me == null) flowOf(SocialState(true)) else combine(
            profileCode(social), social.friends(me.uid).orEmptyOnError(), social.requests(me.uid).orEmptyOnError(),
            social.challenges(me.uid).orEmptyOnError(), clock,
        ) { code, friends, requests, challenges, now -> SocialState(true, false, me, code, friends, requests, challenges, now) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SocialState(true, loading = true))

    private fun profileCode(social: SocialRepository): Flow<String?> = flow {
        emit(null)
        while (true) {
            try { emit(social.ensureProfile()); return@flow } catch (e: CancellationException) { throw e } catch (e: Exception) {
                Log.i(TAG, "Profile not ready", e); delay(10_000)
            }
        }
    }

    private fun <T> Flow<List<T>>.orEmptyOnError(): Flow<List<T>> =
        catch { Log.w(TAG, "Live updates stopped", it); messageChannel.send(R.string.error_online); emit(emptyList()) }

    val achievements = combine(
        app.database.steps().observeDays(), app.database.walks().observe(), app.settings.settings,
        app.settings.settings.map { it.heightCm }.distinctUntilChanged()
            .flatMapLatest { app.database.steps().observeLifetimeMeters(strideMeters(it)) },
        state,
    ) { days, walks, settings, meters, online ->
        val byDay = days.associate { LocalDate.parse(it.day) to it.steps }
        val wins = online.me?.let { winStats(it.uid, online.challenges, online.nowMs) } ?: WinStats(0, 0, 0)
        val stats = Stats(
            byDay.values.maxOrNull() ?: 0, bestStreak(byDay, settings.goal), days.sumOf { it.steps.toLong() }, meters,
            wins.wins, wins.bestStreak, wins.raceWins, walks.filter { !it.estimated }.mapNotNull { it.fastestKmMs }.minOrNull(),
        )
        evaluate(stats, settings.unlocked) to settings.unlocked
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch {
            achievements.collect { value ->
                val (all: List<AchievementState>, known) = value ?: return@collect
                val fresh = all.filter { it.unlocked }.map { it.achievement.id } - known
                if (fresh.isEmpty()) return@collect
                app.settings.unlock(fresh.toSet())
                fresh.forEach { unlockedChannel.trySend(it) }
                if (social?.meNow() != null) quietly { social.publishBadges(known + fresh) }
            }
        }
    }

    /** Runs while the app is on screen. */
    suspend fun keepReporting() {
        while (true) {
            state.value.me?.let { me ->
                quietly { app.challengeSync?.push(me.uid, state.value.challenges, minGapMs = 120_000) }
            }
            delay(30_000)
        }
    }

    private suspend fun quietly(block: suspend () -> Unit) = try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) {
        Log.i(TAG, "Will retry later", e); Unit
    }

    private fun act(done: () -> Unit = {}, block: suspend (SocialRepository) -> Unit) {
        val repo = social ?: return
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                block(repo); done()
            } catch (e: CancellationException) {
                throw e
            } catch (e: GetCredentialCancellationException) {
                Log.i(TAG, "Sign-in closed")
            } catch (e: NoCredentialException) {
                messageChannel.send(R.string.error_no_google)
            } catch (e: Exception) {
                Log.w(TAG, "Action failed", e); messageChannel.send(R.string.error_online)
            } finally {
                busy.value = false
            }
        }
    }

    fun signIn(activity: Context) = act {
        it.signIn(activity); it.ensureProfile()
        val earned = achievements.value?.first.orEmpty().filter { a -> a.unlocked }.map { a -> a.achievement.id }.toSet()
        quietly { it.publishBadges(earned) }
    }
    fun signOut() = act { it.signOut() }
    fun deleteAccount(activity: Context) = act { it.deleteAccount(activity); messageChannel.send(R.string.account_deleted) }

    fun addFriend(input: String, done: () -> Unit) {
        val code = parseFriendCode(input)
        if (code == null) { messageChannel.trySend(R.string.code_invalid); return }
        act {
            val result = it.addByCode(code)
            messageChannel.send(result.message)
            if (result == AddResult.SENT || result == AddResult.NOW_FRIENDS) done()
        }
    }

    fun accept(r: FriendRequest) = act { it.accept(r) }
    fun removeRequest(r: FriendRequest) = act { it.removeRequest(r.id) }
    fun removeFriend(uid: String, done: () -> Unit) = act(done) { it.removeFriend(uid) }
    fun answer(c: Challenge, accept: Boolean) = act { it.answer(c.id, accept) }
    fun create(kind: Kind, metric: Metric, target: Int?, window: LongRange, rivals: List<Friend>, done: () -> Unit) =
        act(done) { it.create(kind, metric, target, window, rivals) }

    suspend fun badgesOf(uid: String): Set<String>? {
        var result: Set<String>? = null
        quietly { result = social?.badgesOf(uid) }
        return result
    }

    private val AddResult.message: Int @StringRes get() = when (this) {
        AddResult.SENT -> R.string.add_sent
        AddResult.NOW_FRIENDS -> R.string.add_now_friends
        AddResult.NOT_FOUND -> R.string.add_not_found
        AddResult.YOURSELF -> R.string.add_yourself
        AddResult.ALREADY_FRIENDS -> R.string.add_already
    }

    private companion object { const val TAG = "SocialViewModel" }
}
