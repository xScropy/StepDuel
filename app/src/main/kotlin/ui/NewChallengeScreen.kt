package app.stepduel.ui

import android.icu.util.Calendar
import android.icu.util.ULocale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.stepduel.R
import app.stepduel.challenges.Kind
import app.stepduel.challenges.Length
import app.stepduel.challenges.Metric
import app.stepduel.challenges.window
import app.stepduel.friends.Friend
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.util.Locale

/** Friday in Egypt, Saturday in most of Europe. */
fun weekendStart(locale: Locale = Locale.getDefault()): DayOfWeek {
    val onset = Calendar.getWeekDataForRegion(ULocale.addLikelySubtags(ULocale.forLocale(locale)).country.ifEmpty { "001" }).weekendOnset
    return if (onset == Calendar.SUNDAY) DayOfWeek.SUNDAY else DayOfWeek.of(onset - 1)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewChallengeScreen(
    friends: List<Friend>, preselected: Set<String>, busy: Boolean, onBack: () -> Unit, onAddFriend: () -> Unit,
    onCreate: (Kind, Metric, Int?, LongRange, List<Friend>) -> Unit,
) = Screen(stringResource(R.string.new_challenge), onBack) {
    var kind by rememberSaveable { mutableStateOf(if (preselected.size > 1) Kind.RACE else Kind.DUEL) }
    var metric by rememberSaveable { mutableStateOf(Metric.STEPS) }
    var target by rememberSaveable { mutableStateOf(50_000) }
    var length by rememberSaveable { mutableStateOf(if (kind == Kind.RACE) Length.WEEK else Length.DAY) }
    var tomorrow by rememberSaveable { mutableStateOf(true) }
    var chosen by rememberSaveable { mutableStateOf(preselected.toList()) }

    Segments(listOf(Kind.DUEL to stringResource(R.string.duel), Kind.RACE to stringResource(R.string.race)), kind, {
        kind = it
        length = if (it == Kind.DUEL) Length.DAY else Length.WEEK
        if (it == Kind.DUEL) chosen = chosen.take(1)
    })
    Muted(if (kind == Kind.DUEL) stringResource(R.string.duel_hint) else stringResource(R.string.race_hint, number(9)))

    Section(stringResource(if (kind == Kind.DUEL) R.string.pick_rival else R.string.pick_rivals))
    if (friends.isEmpty()) EmptyState(R.drawable.ic_group, stringResource(R.string.no_friends), stringResource(R.string.no_friends_body)) {
        BigButton(stringResource(R.string.add_friend), onAddFriend)
    } else Group(friends.map { f ->
        {
            val on = f.uid in chosen
            val toggle = {
                chosen = if (kind == Kind.DUEL) listOf(f.uid) else if (on) chosen - f.uid else if (chosen.size < 9) chosen + f.uid else chosen
            }
            GroupRow(f.name, null, toggle, { Avatar(f.name, duelColors.rival) }) {
                if (kind == Kind.DUEL) RadioButton(on, toggle) else Checkbox(on, { toggle() })
            }
        }
    })

    Section(stringResource(R.string.count_what))
    Segments(listOf(Metric.STEPS to stringResource(R.string.metric_steps), Metric.METERS to stringResource(R.string.distance)), metric, {
        metric = it; target = if (it == Metric.STEPS) 50_000 else 20_000
    })
    if (kind == Kind.RACE) {
        Section(stringResource(R.string.finish_line))
        Chips(if (metric == Metric.STEPS) listOf(20_000, 50_000, 100_000, 200_000) else listOf(10_000, 20_000, 42_000, 100_000), target, { target = it }) {
            targetText(metric, it)
        }
    }
    Section(stringResource(if (kind == Kind.DUEL) R.string.how_long else R.string.time_limit))
    Chips(if (kind == Kind.DUEL) listOf(Length.DAY, Length.WEEKEND, Length.WEEK) else listOf(Length.WEEK, Length.TWO_WEEKS, Length.MONTH), length, { length = it }) {
        if (it == Length.WEEKEND) stringResource(R.string.weekend)
        else pluralStringResource(R.plurals.days, it.days.toInt(), number(it.days.toInt()))
    }
    if (length != Length.WEEKEND) {
        Section(stringResource(R.string.starts))
        Segments(listOf(true to stringResource(R.string.tomorrow), false to stringResource(R.string.now)), tomorrow, { tomorrow = it })
    }
    val time = window(length, tomorrow, ZonedDateTime.now(), weekendStart())
    Panel { Muted(stringResource(R.string.from_to, dateTime(time.first), dateTime(time.last)), Modifier.fillMaxWidth()) }
    BigButton(stringResource(R.string.send_challenge), {
        onCreate(
            kind, metric, target.takeIf { kind == Kind.RACE }, window(length, tomorrow, ZonedDateTime.now(), weekendStart()),
            friends.filter { it.uid in chosen },
        )
    }, enabled = !busy && friends.any { it.uid in chosen })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(options: List<T>, selected: T, onSelect: (T) -> Unit, label: @Composable (T) -> String) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (o in options) FilterChip(o == selected, { onSelect(o) }, { Text(label(o)) }, shape = MaterialTheme.shapes.small)
    }
