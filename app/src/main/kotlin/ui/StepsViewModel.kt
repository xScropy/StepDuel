package app.stepduel.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.stepduel.StepDuelApp
import app.stepduel.achievements.currentStreak
import app.stepduel.steps.FoundWalk
import app.stepduel.steps.MINUTE_MS
import app.stepduel.steps.MinuteSteps
import app.stepduel.steps.PeriodSummary
import app.stepduel.steps.SourceStatus
import app.stepduel.steps.Totals
import app.stepduel.steps.dayStartMs
import app.stepduel.steps.findWalks
import app.stepduel.steps.hasStepPermission
import app.stepduel.steps.stepsByDay
import app.stepduel.steps.stepsByHour
import app.stepduel.steps.summarize
import app.stepduel.steps.totals
import app.stepduel.steps.walkingSpeed
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TodayState(val steps: Int, val goal: Int, val totals: Totals, val hours: List<Int>, val streak: Int,
    val speedMps: Double?, val walks: List<FoundWalk>)
/** Today against yesterday up to the same time of day. */
data class Ghost(val today: Int, val yesterdaySoFar: Int, val yesterdayTotal: Int)
data class HistoryState(
    val monthly: Boolean, val start: LocalDate, val endExclusive: LocalDate, val today: LocalDate,
    val days: List<Int>, val summary: PeriodSummary, val goal: Int,
)

@OptIn(ExperimentalCoroutinesApi::class)
class StepsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StepDuelApp
    private val monthly = MutableStateFlow(false)
    private val offset = MutableStateFlow(0L)
    val status = MutableStateFlow(if (hasStepPermission(application)) SourceStatus.READY else SourceStatus.NEEDS_PERMISSION)
    val settings = app.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Restarts everything on screen at midnight and after a time zone change. */
    private val today: Flow<LocalDate> = flow {
        while (true) { emit(LocalDate.now()); delay(15_000) }
    }.distinctUntilChanged()

    private val minuteTicks: Flow<Unit> = flow { while (true) { emit(Unit); delay(60_000) } }

    private fun minutes(from: LocalDate, to: LocalDate): Flow<List<MinuteSteps>> {
        val zone = ZoneId.systemDefault()
        return app.steps.observe(dayStartMs(from, zone), dayStartMs(to, zone))
    }

    // Restarted by the permission grant, because the sensor can't be read before it.
    private val sensorReady = MutableStateFlow(0)

    val todayState: StateFlow<TodayState?> = today.flatMapLatest { day ->
        combine(
            minutes(day, day.plusDays(1)), app.settings.settings, liveSteps(day), app.database.steps().observeDays(),
        ) { m, s, shown, days ->
            val byDay = days.associate { LocalDate.parse(it.day) to it.steps } + (day to shown)
            TodayState(
                shown, s.goal, totals(m, s.heightCm), stepsByHour(m, ZoneId.systemDefault()), currentStreak(byDay, s.goal, day),
                walkingSpeed(m, s.heightCm), findWalks(m, s.heightCm),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000), null)

    val ghost: StateFlow<Ghost?> = today.flatMapLatest { day ->
        combine(minutes(day.minusDays(1), day), todayState, minuteTicks) { yesterday, now, _ ->
            val zone = ZoneId.systemDefault()
            val time = LocalTime.now(zone)
            now?.let {
                Ghost(
                    it.steps,
                    yesterday.filter { m -> Instant.ofEpochMilli(m.minute * MINUTE_MS).atZone(zone).toLocalTime() < time }.sumOf { m -> m.steps },
                    yesterday.sumOf { m -> m.steps },
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000), null)

    val walks = app.database.walks().observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000), emptyList())

    private fun liveSteps(day: LocalDate): Flow<Int> {
        val zone = ZoneId.systemDefault()
        return sensorReady.flatMapLatest { app.steps.observeNow(dayStartMs(day, zone), dayStartMs(day.plusDays(1), zone)) }
    }

    val historyState: StateFlow<HistoryState?> =
        combine(today, monthly, offset) { t, m, o -> Triple(t, m, o) }.flatMapLatest { (day, month, back) ->
            val (start, end) = period(day, month, back)
            combine(minutes(start, end), app.settings.settings) { m, s ->
                val zone = ZoneId.systemDefault()
                val byDay = stepsByDay(m, zone)
                val since = s.trackingSinceMs?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: day
                HistoryState(
                    month, start, end, day,
                    generateSequence(start) { it.plusDays(1) }.takeWhile { it < end }.map { byDay[it] ?: 0 }.toList(),
                    summarize(byDay, start, end, since, day), s.goal,
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000), null)

    private fun period(day: LocalDate, month: Boolean, back: Long): Pair<LocalDate, LocalDate> {
        if (month) {
            val start = day.withDayOfMonth(1).minusMonths(back)
            return start to start.plusMonths(1)
        }
        val firstDay = WeekFields.of(Locale.getDefault()).firstDayOfWeek
        val start = day.with(TemporalAdjusters.previousOrSame(firstDay)).minusWeeks(back)
        return start to start.plusWeeks(1)
    }

    fun showMonthly(value: Boolean) { offset.value = 0; monthly.value = value }
    fun movePeriod(back: Long) { offset.value = maxOf(0, offset.value + back) }
    fun permissionChanged() { sensorReady.value++; refresh() }

    fun refresh() { viewModelScope.launch { syncOnce() } }

    /** Runs while the app is on screen. */
    suspend fun keepFresh() { while (true) { syncOnce(); delay(30_000) } }

    private suspend fun syncOnce() {
        status.value = try {
            app.steps.sync()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("StepsViewModel", "Sync failed", e); SourceStatus.FAILED
        }
    }

    fun setGoal(steps: Int) { viewModelScope.launch { app.settings.setGoal(steps.coerceIn(1_000, 50_000)) } }
    fun setHeight(cm: Int) { viewModelScope.launch { app.settings.setHeight(cm.coerceIn(100, 230)) } }
}
