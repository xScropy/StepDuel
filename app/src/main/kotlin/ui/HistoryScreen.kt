package app.stepduel.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.stepduel.R
import java.time.format.TextStyle

@Composable
fun HistoryScreen(state: HistoryState?, onBack: () -> Unit, onMonthly: (Boolean) -> Unit, onMove: (Long) -> Unit) =
    Screen(stringResource(R.string.tab_history), onBack) {
        if (state == null) return@Screen
        Segments(listOf(false to stringResource(R.string.week), true to stringResource(R.string.month)), state.monthly, onMonthly)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ onMove(1) }) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.previous)) }
            Text(
                periodTitle(state), Modifier.weight(1f), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            )
            IconButton({ onMove(-1) }, enabled = state.endExclusive <= state.today) {
                Icon(painterResource(R.drawable.ic_forward), stringResource(R.string.next))
            }
        }
        Panel {
            RollingNumber(state.summary.total, MaterialTheme.typography.displaySmall)
            Muted(stringResource(R.string.steps))
            BarChart(
                state.days, dayLabels(state), { state.start.plusDays(it.toLong()).format(datePattern("EEEdMMM")) },
                Modifier.padding(top = 12.dp), state.goal,
            )
            Text(
                stringResource(R.string.goal_of, number(state.goal)), Modifier.padding(top = 8.dp), duelColors.win,
                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
            )
        }
        Panel {
            val best = state.summary.bestDay
            if (best == null) Muted(stringResource(R.string.no_steps_period))
            else Row {
                Stat(stringResource(R.string.daily_average), number(state.summary.dailyAverage), Modifier.weight(1f))
                Stat(
                    stringResource(R.string.best_day) + " · " + best.format(datePattern("dMMM")),
                    number(state.summary.bestSteps), Modifier.weight(1f),
                )
            }
        }
    }

@Composable
private fun periodTitle(state: HistoryState): String =
    if (state.monthly) state.start.format(datePattern("LLLLyyyy"))
    else state.start.format(datePattern("dMMM")) + " – " + state.endExclusive.minusDays(1).format(datePattern("dMMM"))

@Composable
private fun dayLabels(state: HistoryState): List<String> {
    if (state.monthly) return listOf(1, 8, 15, 22, 29).filter { it <= state.days.size }.map { number(it) }
    // Short Arabic day names are full words, so Arabic uses the one-letter form.
    val style = if (currentLocale().language == "ar") TextStyle.NARROW_STANDALONE else TextStyle.SHORT_STANDALONE
    return List(7) { state.start.plusDays(it.toLong()).dayOfWeek.getDisplayName(style, currentLocale()) }
}
