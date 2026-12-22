package app.stepduel.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.stepduel.R
import app.stepduel.achievements.Achievement
import app.stepduel.achievements.AchievementState
import app.stepduel.achievements.Measure
import app.stepduel.data.Settings

@Composable
fun ProfileScreen(
    settings: Settings?, social: SocialState, achievements: List<AchievementState>, busy: Boolean,
    onGoal: (Int) -> Unit, onHeight: (Int) -> Unit, onAchievements: () -> Unit,
    onSignIn: () -> Unit, onSignOut: () -> Unit, onDelete: () -> Unit,
) = Screen(social.me?.name ?: stringResource(R.string.tab_profile)) {
    if (settings == null) return@Screen
    var deleting by rememberSaveable { mutableStateOf(false) }
    val earned = achievements.count { it.unlocked }
    Section(stringResource(R.string.achievements), stringResource(R.string.see_all), onAchievements)
    Muted(stringResource(R.string.earned_of, number(earned), number(achievements.size)), Modifier.padding(start = 4.dp))
    // Earned first, then whatever is closest.
    AchievementGrid(achievements.sortedWith(compareByDescending<AchievementState> { it.unlocked }.thenByDescending { it.fraction }).take(3))

    Section(stringResource(R.string.settings))
    Group(listOf(
        { Stepper(stringResource(R.string.daily_goal), number(settings.goal), null, { onGoal(settings.goal - 500) }, { onGoal(settings.goal + 500) }) },
        {
            Stepper(
                stringResource(R.string.height), stringResource(R.string.height_cm, number(settings.heightCm)), stringResource(R.string.height_why),
                { onHeight(settings.heightCm - 1) }, { onHeight(settings.heightCm + 1) },
            )
        },
    ))
    if (social.available && !social.loading) {
        Section(stringResource(R.string.account))
        if (social.me == null) BigButton(stringResource(R.string.sign_in_google), onSignIn, enabled = !busy)
        else Group(listOf(
            { GroupRow(stringResource(R.string.sign_out), null, onSignOut) },
            { GroupRow(stringResource(R.string.delete_account), stringResource(R.string.delete_account_hint), { deleting = true }) },
        ))
    }
    Muted(stringResource(R.string.privacy_note), Modifier.padding(horizontal = 4.dp))
    if (deleting) Confirm(
        stringResource(R.string.delete_account_title), stringResource(R.string.delete_account_body),
        stringResource(R.string.delete_account), { deleting = false }, onDelete,
    )
}

@Composable
private fun Stepper(label: String, value: String, note: String?, onLess: () -> Unit, onMore: () -> Unit) = Row(
    Modifier.padding(horizontal = 20.dp, vertical = 14.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
) {
    val haptics = LocalHapticFeedback.current
    Column(Modifier.weight(1f)) {
        Muted(label)
        Text(value, style = MaterialTheme.typography.titleLarge.merge(Figures))
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    FilledTonalIconButton({ haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onLess() }) {
        Icon(painterResource(R.drawable.ic_remove), stringResource(R.string.decrease, label))
    }
    FilledTonalIconButton({ haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onMore() }) {
        Icon(painterResource(R.drawable.ic_add), stringResource(R.string.increase, label))
    }
}

@Composable
fun AchievementsScreen(all: List<AchievementState>, onBack: () -> Unit) = Screen(stringResource(R.string.achievements), onBack) {
    Muted(stringResource(R.string.earned_of, number(all.count { it.unlocked }), number(all.size)), Modifier.padding(start = 4.dp))
    AchievementGrid(all)
}

@Composable
fun AchievementGrid(items: List<AchievementState>) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    for (row in items.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (a in row) Medal(a, Modifier.weight(1f))
        repeat(3 - row.size) { Box(Modifier.weight(1f)) }
    }
}

@Composable
private fun Medal(state: AchievementState, modifier: Modifier) {
    val color = if (state.unlocked) duelColors.win else MaterialTheme.colorScheme.onSurfaceVariant
    val track = MaterialTheme.colorScheme.surfaceVariant
    Column(
        modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(84.dp), Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val stroke = Stroke(6.dp.toPx(), cap = StrokeCap.Round)
                val inset = stroke.width / 2
                val arc = Size(size.width - stroke.width, size.height - stroke.width)
                if (state.unlocked) drawCircle(color.copy(alpha = 0.16f))
                drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = stroke)
                if (state.fraction > 0f) drawArc(color, -90f, 360 * state.fraction, false, Offset(inset, inset), arc, style = stroke)
            }
            Icon(painterResource(state.achievement.icon), null, Modifier.size(32.dp), color)
        }
        Text(achievementTitle(state.achievement), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
        Text(
            stringResource(if (state.unlocked) R.string.earned else R.string.percent, number((state.fraction * 100).toInt())),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val Achievement.icon get() = when (measure) {
    Measure.WINS, Measure.WIN_STREAK, Measure.RACE_WINS -> R.drawable.ic_trophy
    Measure.STREAK -> R.drawable.ic_flame
    Measure.FAST_KM -> R.drawable.ic_speed
    Measure.LIFETIME_KM -> R.drawable.ic_place
    else -> R.drawable.ic_prints
}

@Composable
fun achievementTitle(a: Achievement): String = when (a.measure) {
    Measure.BEST_DAY -> stringResource(R.string.ach_day, number(a.target))
    Measure.STREAK -> pluralStringResource(R.plurals.streak_days, a.target, number(a.target))
    Measure.LIFETIME_STEPS -> stringResource(R.string.ach_total, number(a.target))
    Measure.LIFETIME_KM -> stringResource(R.string.ach_km, number(a.target))
    Measure.WINS -> if (a.target == 1) stringResource(R.string.ach_first_win) else pluralStringResource(R.plurals.wins, a.target, number(a.target))
    Measure.WIN_STREAK -> pluralStringResource(R.plurals.wins_in_a_row, a.target, number(a.target))
    Measure.RACE_WINS -> stringResource(R.string.ach_race)
    Measure.FAST_KM -> stringResource(R.string.ach_fast, number(a.target))
}
