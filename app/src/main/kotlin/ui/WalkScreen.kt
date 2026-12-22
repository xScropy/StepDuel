package app.stepduel.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stepduel.R
import app.stepduel.data.WalkRow
import app.stepduel.walk.WalkState
import app.stepduel.walk.paceSeconds

@Composable
fun WalkScreen(walks: List<WalkRow>, onStart: () -> Unit) = Screen(stringResource(R.string.tab_walk)) {
    EmptyState(R.drawable.ic_walk, stringResource(R.string.walk_title), stringResource(R.string.walk_body)) {
        BigButton(stringResource(R.string.start_walk), onStart, icon = R.drawable.ic_play)
    }
    if (walks.isNotEmpty()) {
        Section(stringResource(R.string.recent_walks))
        Group(walks.take(30).map { w ->
            {
                val pace = paceSeconds(w.meters / (w.durationMs / 1000.0).coerceAtLeast(1.0))
                GroupRow(dateTime(w.startMs), clock(w.durationMs / 1000) + " · " + paceText(pace)) {
                    Text((if (w.estimated) "≈ " else "") + kilometers(w.meters), style = MaterialTheme.typography.titleMedium.merge(Figures))
                }
            }
        })
    }
}

@Composable
fun paceText(seconds: Int?) = stringResource(R.string.per_km, seconds?.let { clock(it.toLong()) } ?: "—")

/** Full screen, readable at arm's length. Finish only appears while paused, so it can't be hit by accident. */
@Composable
fun LiveWalkScreen(walk: WalkState, onPause: () -> Unit, onResume: () -> Unit, onFinish: () -> Unit) = Surface(
    color = MaterialTheme.colorScheme.background,
) {
    val haptics = LocalHapticFeedback.current
    fun tap(action: () -> Unit) = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); action() }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        Arrangement.SpaceBetween, Alignment.CenterHorizontally,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Badge(
                stringResource(if (walk.running) R.string.walk_running else R.string.walk_paused),
                if (walk.running) MaterialTheme.colorScheme.primary else duelColors.win,
            )
            Spacer(Modifier.height(36.dp))
            Text(
                paceSeconds(walk.speedMps)?.let { clock(it.toLong()) } ?: "—", maxLines = 1,
                style = MaterialTheme.typography.displayLarge.merge(Figures), fontSize = 96.sp, lineHeight = 104.sp, fontWeight = FontWeight.Black,
            )
            Text(stringResource(R.string.pace_unit), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(36.dp))
        }
        Panel {
            Row(Modifier.fillMaxWidth()) {
                Stat(stringResource(R.string.speed), stringResource(R.string.kmh, decimal((walk.speedMps ?: 0.0) * 3.6, 1)), Modifier.weight(1f))
                Stat(stringResource(R.string.distance), kilometers(walk.meters), Modifier.weight(1f))
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth()) {
                Stat(stringResource(R.string.time), clock(walk.activeMs / 1000), Modifier.weight(1f))
                Stat(stringResource(R.string.metric_steps), number(walk.steps), Modifier.weight(1f))
            }
            if (walk.estimated) Muted(stringResource(R.string.estimated), Modifier.padding(top = 16.dp))
        }
        Row(Modifier.padding(top = 36.dp), Arrangement.spacedBy(36.dp)) {
            if (walk.running) RoundButton(R.drawable.ic_pause, stringResource(R.string.pause), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, tap(onPause))
            else {
                RoundButton(R.drawable.ic_stop, stringResource(R.string.finish), MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError, tap(onFinish))
                RoundButton(R.drawable.ic_play, stringResource(R.string.resume), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, tap(onResume))
            }
        }
    }
}

@Composable
private fun RoundButton(@DrawableRes icon: Int, label: String, color: Color, content: Color, onClick: () -> Unit) =
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(onClick, Modifier.size(88.dp).semantics { contentDescription = label }, shape = CircleShape, color = color, contentColor = content) {
            Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), null, Modifier.size(40.dp)) }
        }
        Text(label, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelLarge)
    }

/** First launch: says what the app is for before Android asks for anything. */
@Composable
fun Onboarding(blocked: Boolean, onAllow: () -> Unit, onSettings: () -> Unit, onSkip: () -> Unit) = Surface(
    color = MaterialTheme.colorScheme.background,
) {
  Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.Center) {
        Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black)
        Text(
            stringResource(R.string.welcome_body), Modifier.padding(top = 12.dp, bottom = 32.dp),
            MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium,
        )
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Lane(stringResource(R.string.you), number(7_420), 0.82f, duelColors.me, true)
                Lane(stringResource(R.string.a_friend), number(6_180), 0.68f, duelColors.rival, false)
            }
        }
        Muted(stringResource(if (blocked) R.string.permission_denied_body else R.string.permission_body), Modifier.padding(top = 24.dp))
    }
    BigButton(
        stringResource(if (blocked) R.string.permission_settings else R.string.permission_allow), if (blocked) onSettings else onAllow,
        Modifier.padding(top = 16.dp),
    )
    androidx.compose.material3.TextButton(onSkip, Modifier.fillMaxWidth().padding(top = 4.dp)) { Text(stringResource(R.string.not_now)) }
  }
}
