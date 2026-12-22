package app.stepduel.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.stepduel.R
import app.stepduel.steps.SourceStatus
import app.stepduel.steps.TestStepControls
import app.stepduel.walk.paceSeconds

@Composable
fun TodayScreen(
    state: TodayState?, status: SourceStatus, permissionBlocked: Boolean,
    onAllow: () -> Unit, onOpenSettings: () -> Unit, onHistory: () -> Unit, onTestChange: () -> Unit,
) = Screen(stringResource(R.string.tab_today)) {
    when (status) {
        SourceStatus.NEEDS_PERMISSION -> EmptyState(
            R.drawable.ic_walk, stringResource(R.string.permission_title),
            stringResource(if (permissionBlocked) R.string.permission_denied_body else R.string.permission_body),
        ) {
            BigButton(
                stringResource(if (permissionBlocked) R.string.permission_settings else R.string.permission_allow),
                if (permissionBlocked) onOpenSettings else onAllow,
            )
        }
        SourceStatus.PLAY_SERVICES_OUTDATED -> Panel { Text(stringResource(R.string.play_outdated)) }
        SourceStatus.FAILED -> Panel { Text(stringResource(R.string.recording_failed)) }
        SourceStatus.READY -> Unit
    }
    if (state != null) {
        GoalRing(state.steps, state.goal)
        if (status == SourceStatus.READY) Muted(stringResource(R.string.counting_all_day), Modifier.fillMaxWidth(), TextAlign.Center)
        if (state.streak > 0) Box(Modifier.fillMaxWidth(), Alignment.Center) {
            Badge(pluralStringResource(R.plurals.streak_days, state.streak, number(state.streak)), duelColors.win)
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(R.drawable.ic_place, duelColors.me, stringResource(R.string.distance), kilometers(state.totals.meters), Modifier.weight(1f))
                StatTile(
                    R.drawable.ic_timer, duelColors.rival, stringResource(R.string.active_time),
                    stringResource(R.string.minutes_short, number(state.totals.activeMinutes)), Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(R.drawable.ic_speed, duelColors.win, stringResource(R.string.walking_speed), speedText(state.speedMps), Modifier.weight(1f))
                StatTile(R.drawable.ic_walk, duelColors.me, stringResource(R.string.walking_pace), paceText(paceSeconds(state.speedMps)), Modifier.weight(1f))
            }
        }
        if (state.walks.isNotEmpty()) {
            Section(stringResource(R.string.walks_today))
            Group(state.walks.reversed().map { w ->
                {
                    GroupRow(timeRange(w.startMs, w.endMs), speedText(w.speedMps) + " · " + paceText(paceSeconds(w.speedMps))) {
                        Text(kilometers(w.meters), style = MaterialTheme.typography.titleMedium.merge(Figures))
                    }
                }
            })
        }
        Panel {
            Text(stringResource(R.string.by_hour), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            BarChart(state.hours, listOf(0, 6, 12, 18).map { hourLabel(it) }, { hourLabel(it) }, Modifier.padding(top = 4.dp))
        }
        Group(listOf({
            GroupRow(stringResource(R.string.tab_history), stringResource(R.string.history_hint), onHistory) { Chevron() }
        }))
    }
    TestStepControls(onTestChange)
}

@Composable
private fun GoalRing(steps: Int, goal: Int) {
    val progress by animateFloatAsState(
        (steps.toFloat() / goal).coerceIn(0f, 1f), spring(Spring.DampingRatioNoBouncy, Spring.StiffnessVeryLow), label = "goal",
    )
    val track = MaterialTheme.colorScheme.surfaceVariant
    val fill = if (steps >= goal) duelColors.win else MaterialTheme.colorScheme.primary
    val start = lerp(fill, MaterialTheme.colorScheme.background, 0.35f)
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(260.dp)) {
            val stroke = Stroke(22.dp.toPx(), cap = StrokeCap.Round)
            val inset = stroke.width / 2
            val arc = Size(size.width - stroke.width, size.height - stroke.width)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = stroke)
            if (progress > 0f) rotate(-90f) {
                // Starts a little late so the round cap at the top keeps the first colour.
                drawArc(Brush.sweepGradient(0f to start, 0.9f to fill, 1f to start), 0f, 360 * progress, false, Offset(inset, inset), arc, style = stroke)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(painterResource(R.drawable.ic_prints), null, Modifier.padding(bottom = 4.dp).size(34.dp), fill)
            RollingNumber(steps, MaterialTheme.typography.displayMedium)
            Text(stringResource(R.string.steps), style = MaterialTheme.typography.titleMedium)
            Muted(
                if (steps >= goal) stringResource(R.string.goal_reached) else stringResource(R.string.to_go, number(goal - steps)),
                Modifier.padding(top = 4.dp),
            )
        }
    }
}
