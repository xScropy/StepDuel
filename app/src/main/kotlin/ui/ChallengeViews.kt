package app.stepduel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.stepduel.R
import app.stepduel.challenges.Challenge
import app.stepduel.challenges.Kind
import app.stepduel.challenges.Metric
import app.stepduel.challenges.Outcome
import app.stepduel.challenges.finished
import app.stepduel.challenges.leader
import app.stepduel.challenges.outcome
import app.stepduel.challenges.standings

@Composable
fun ChallengesScreen(
    state: SocialState, ghost: Ghost?, busy: Boolean,
    onSignIn: () -> Unit, onNew: () -> Unit, onOpen: (Challenge) -> Unit, onAnswer: (Challenge, Boolean) -> Unit,
) = Screen(
    stringResource(R.string.tab_challenges),
    actions = {
        if (state.me != null) IconButton(onNew) { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.new_challenge)) }
    },
) {
    if (ghost != null) GhostPanel(ghost)
    val me = state.me?.uid
    if (me == null) { if (!state.loading) SignInPanel(state.available, busy, onSignIn); return@Screen }

    val byState = state.challenges.groupBy { c ->
        val o = outcome(c, state.nowMs)
        when {
            me !in c.accepted && me !in c.declined && state.nowMs < c.endMs -> "invite"
            me !in c.accepted -> "hidden"
            o.finished -> "past"
            else -> "active"
        }
    }
    byState["invite"]?.let { invites ->
        Section(stringResource(R.string.invitations))
        for (c in invites.sortedBy { it.startMs }) Panel {
            Text(stringResource(R.string.invited_you, c.names[c.creator].orEmpty()), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Muted(terms(c), Modifier.padding(top = 2.dp, bottom = 14.dp))
            AnswerButtons(busy) { onAnswer(c, it) }
        }
    }
    val active = byState["active"].orEmpty().sortedBy { it.endMs }
    if (active.isEmpty()) EmptyState(R.drawable.ic_trophy, stringResource(R.string.no_challenges), stringResource(R.string.no_challenges_body)) {
        BigButton(stringResource(R.string.new_challenge), onNew, icon = R.drawable.ic_add)
    } else {
        Section(stringResource(R.string.active_challenges))
        for (c in active) ChallengePanel(c, me, state.nowMs) { onOpen(c) }
    }
    byState["past"]?.let { past ->
        Section(stringResource(R.string.results))
        Group(past.sortedByDescending { it.endMs }.take(30).map { c ->
            {
                GroupRow(title(c, me), statusText(c, me, state.nowMs), { onOpen(c) }) {
                    Icon(
                        painterResource(R.drawable.ic_trophy), null,
                        tint = if (outcome(c, state.nowMs) == Outcome.Won(me)) duelColors.win else MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        })
    }
}

@Composable
private fun GhostPanel(g: Ghost) = Hero {
    val ahead = g.today - g.yesterdaySoFar
    Text(stringResource(R.string.you_vs_yesterday), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    if (g.yesterdayTotal > 0) Text(
        (if (ahead > 0) "\u200E+" else if (ahead < 0) "\u200E−" else "") + number(kotlin.math.abs(ahead)),
        Modifier.padding(top = 6.dp), if (ahead >= 0) duelColors.win else Color.White,
        style = MaterialTheme.typography.displayMedium.merge(Figures), fontWeight = FontWeight.Black, maxLines = 1,
    )
    Text(
        when {
            g.yesterdayTotal == 0 -> stringResource(R.string.ghost_none)
            ahead > 0 -> stringResource(R.string.ghost_ahead)
            ahead < 0 -> stringResource(R.string.ghost_behind)
            else -> stringResource(R.string.ghost_even)
        },
        Modifier.padding(top = 2.dp, bottom = 20.dp), Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyLarge,
    )
    val scale = maxOf(g.today, g.yesterdayTotal, 1).toFloat()
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Lane(stringResource(R.string.you), number(g.today), g.today / scale, duelColors.win, ahead > 0, icon = R.drawable.ic_profile)
        Lane(stringResource(R.string.yesterday), number(g.yesterdaySoFar), g.yesterdaySoFar / scale, Color.White, ahead < 0, icon = R.drawable.ic_today)
    }
}

@Composable
fun SignInPanel(available: Boolean, busy: Boolean, onSignIn: () -> Unit) =
    if (!available) EmptyState(R.drawable.ic_group, stringResource(R.string.offline_title), stringResource(R.string.offline_body))
    else EmptyState(R.drawable.ic_group, stringResource(R.string.sign_in_title), stringResource(R.string.sign_in_body)) {
        BigButton(stringResource(R.string.sign_in_google), onSignIn, enabled = !busy)
    }

@Composable
fun AnswerButtons(busy: Boolean, onAnswer: (Boolean) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    val shape = MaterialTheme.shapes.medium
    FilledTonalButton({ onAnswer(false) }, Modifier.weight(1f).heightIn(min = 50.dp), !busy, shape) { Text(stringResource(R.string.decline)) }
    Button({ onAnswer(true) }, Modifier.weight(1f).heightIn(min = 50.dp), !busy, shape) { Text(stringResource(R.string.accept)) }
}

@Composable
private fun ChallengePanel(c: Challenge, me: String, nowMs: Long, onClick: () -> Unit) = Panel(onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title(c, me), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Badge(timeText(c, nowMs), MaterialTheme.colorScheme.primary)
    }
    Muted(statusText(c, me, nowMs), Modifier.padding(top = 2.dp, bottom = 18.dp))
    Standings(c, me, limit = 3)
}

/** Two players get a scoreboard, more get lanes. */
@Composable
fun Standings(c: Challenge, me: String, limit: Int = Int.MAX_VALUE) {
    val rival = c.players.firstOrNull { it != me }
    if (c.kind == Kind.DUEL && rival != null && me in c.accepted && rival in c.accepted) Scoreboard(
        stringResource(R.string.you), c.names[rival].orEmpty(), c.progressOf(me).value, c.progressOf(rival).value,
    ) { amount(c.metric, it) } else Lanes(c, me, limit)
}

@Composable
fun Lanes(c: Challenge, me: String, limit: Int = Int.MAX_VALUE) {
    val order = standings(c)
    // My own lane always stays visible, even from tenth place.
    val shown = if (order.size <= limit || me in order.take(limit)) order.take(limit) else order.take(limit - 1) + me
    val scale = maxOf(c.target ?: 0, order.maxOfOrNull { c.progressOf(it).value } ?: 0, 1).toFloat()
    val first = leader(c)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        for (uid in shown) {
            val p = c.progressOf(uid)
            Lane(
                playerName(c, uid, me), amount(c.metric, p.value), p.value / scale,
                if (uid == me) duelColors.me else duelColors.rival, uid == first,
                p.reachedAtMs?.let { stringResource(R.string.finished_at, dateTime(it)) },
            )
        }
        val waiting = c.players.filter { it !in c.accepted && it !in c.declined }
        if (waiting.isNotEmpty()) Muted(stringResource(R.string.waiting_for, waiting.map { c.names[it].orEmpty() }.joinToString()))
    }
}

@Composable
fun amount(metric: Metric, value: Int) = if (metric == Metric.STEPS) number(value) else kilometers(value.toDouble())

@Composable
fun playerName(c: Challenge, uid: String, me: String) = if (uid == me) stringResource(R.string.you) else c.names[uid].orEmpty()

@Composable
fun title(c: Challenge, me: String): String =
    if (c.kind == Kind.DUEL) stringResource(R.string.duel_with, c.names[c.players.first { it != me }].orEmpty())
    else stringResource(R.string.race_to, targetText(c.metric, c.target ?: 0))

@Composable
fun targetText(metric: Metric, target: Int) =
    if (metric == Metric.STEPS) stringResource(R.string.n_steps, number(target)) else stringResource(R.string.km, number(target / 1000))

@Composable
fun terms(c: Challenge): String = (
    if (c.kind == Kind.DUEL) stringResource(if (c.metric == Metric.STEPS) R.string.terms_duel_steps else R.string.terms_duel_km)
    else stringResource(R.string.terms_race, targetText(c.metric, c.target ?: 0))
    ) + "\n" + stringResource(R.string.from_to, dateTime(c.startMs), dateTime(c.endMs))

@Composable
private fun timeText(c: Challenge, nowMs: Long) = when {
    nowMs < c.startMs -> stringResource(R.string.starts_in, duration(c.startMs - nowMs))
    nowMs < c.endMs -> stringResource(R.string.time_left, duration(c.endMs - nowMs))
    else -> stringResource(R.string.ended)
}

@Composable
fun statusText(c: Challenge, me: String, nowMs: Long): String = when (val o = outcome(c, nowMs)) {
    Outcome.Invited -> stringResource(R.string.status_invited)
    Outcome.Upcoming -> stringResource(R.string.status_upcoming)
    Outcome.Settling -> stringResource(R.string.status_settling)
    Outcome.NoWinner -> stringResource(R.string.status_no_winner)
    Outcome.NotPlayed -> stringResource(R.string.status_not_played)
    is Outcome.Draw -> stringResource(R.string.status_draw)
    is Outcome.Won -> if (o.uid == me) stringResource(R.string.status_you_won) else stringResource(R.string.status_won, c.names[o.uid].orEmpty())
    Outcome.Live -> {
        val first = leader(c)
        val gap = first?.let { f -> c.progressOf(f).value - (standings(c).filter { it != f }.maxOfOrNull { c.progressOf(it).value } ?: 0) } ?: 0
        when (first) {
            null -> stringResource(R.string.status_even)
            me -> stringResource(R.string.status_you_lead, amount(c.metric, gap))
            else -> stringResource(R.string.status_you_trail, c.names[first].orEmpty(), amount(c.metric, c.progressOf(first).value - c.progressOf(me).value))
        }
    }
}

@Composable
fun ChallengeScreen(
    c: Challenge?, state: SocialState, busy: Boolean, onBack: () -> Unit, onAnswer: (Boolean) -> Unit, onAgain: () -> Unit,
) {
    val me = state.me?.uid
    if (c == null || me == null) { Screen("", onBack) { Muted(stringResource(R.string.challenge_missing)) }; return }
    val result = outcome(c, state.nowMs)
    Screen(title(c, me), onBack) {
        if (result == Outcome.Won(me)) Hero {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                Icon(painterResource(R.drawable.ic_trophy), null, Modifier.size(76.dp), duelColors.win)
                Text(statusText(c, me, state.nowMs), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black)
            }
        }
        Panel {
            if (result != Outcome.Won(me)) Text(statusText(c, me, state.nowMs), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Muted(timeText(c, state.nowMs), Modifier.padding(top = 2.dp, bottom = 20.dp))
            Standings(c, me)
        }
        if (me !in c.accepted && me !in c.declined && state.nowMs < c.endMs) AnswerButtons(busy, onAnswer)
        Panel {
            Text(stringResource(R.string.rules), Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Muted(terms(c), Modifier.fillMaxWidth())
        }
        if (result.finished) BigButton(stringResource(R.string.rematch), onAgain, icon = R.drawable.ic_trophy)
    }
}
