package app.stepduel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stepduel.R
import app.stepduel.achievements.Stats
import app.stepduel.achievements.evaluate
import app.stepduel.challenges.recordAgainst
import app.stepduel.friends.Friend
import app.stepduel.friends.FriendRequest

@Composable
fun FriendsScreen(
    state: SocialState, busy: Boolean, onSignIn: () -> Unit, onShare: (String) -> Unit, onAdd: (String, () -> Unit) -> Unit,
    onAccept: (FriendRequest) -> Unit, onRemoveRequest: (FriendRequest) -> Unit, onOpen: (Friend) -> Unit,
) = Screen(stringResource(R.string.tab_friends)) {
    val me = state.me?.uid
    if (me == null) { if (!state.loading) SignInPanel(state.available, busy, onSignIn); return@Screen }
    var input by rememberSaveable { mutableStateOf("") }
    val submit = { onAdd(input) { input = "" } }
    Panel {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            Muted(stringResource(R.string.your_code))
            // Codes are Latin letters and read left to right in both languages.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(state.code ?: "······", style = MaterialTheme.typography.displaySmall.merge(Figures), letterSpacing = 6.sp)
            }
            BigButton(stringResource(R.string.share_code), { state.code?.let(onShare) }, Modifier.padding(top = 8.dp), R.drawable.ic_share, state.code != null)
        }
    }
    Panel {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                input, { input = it.take(12) }, Modifier.weight(1f), label = { Text(stringResource(R.string.friend_code)) },
                singleLine = true, shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
            )
            FilledIconButton(submit, enabled = !busy && input.isNotBlank()) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_friend))
            }
        }
    }
    val incoming = state.requests.filter { it.to.uid == me }
    if (incoming.isNotEmpty()) {
        Section(stringResource(R.string.requests))
        Group(incoming.map { r ->
            {
                GroupRow(r.from.name, null, null, { Avatar(r.from.name, duelColors.rival) }) {
                    IconButton({ onRemoveRequest(r) }, enabled = !busy) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.decline)) }
                    FilledIconButton({ onAccept(r) }, enabled = !busy) { Icon(painterResource(R.drawable.ic_check), stringResource(R.string.accept)) }
                }
            }
        })
    }
    Section(stringResource(R.string.tab_friends))
    if (state.friends.isEmpty()) EmptyState(R.drawable.ic_group, stringResource(R.string.no_friends), stringResource(R.string.no_friends_body))
    else Group(state.friends.map { f ->
        {
            val r = recordAgainst(f.uid, me, state.challenges, state.nowMs)
            GroupRow(f.name, stringResource(R.string.record, number(r.wins), number(r.losses)), { onOpen(f) }, { Avatar(f.name, duelColors.rival) }) { Chevron() }
        }
    })
    val sent = state.requests.filter { it.from.uid == me }
    if (sent.isNotEmpty()) {
        Section(stringResource(R.string.sent_requests))
        Group(sent.map { r ->
            {
                GroupRow(r.to.name, stringResource(R.string.waiting)) {
                    TextButton({ onRemoveRequest(r) }, enabled = !busy) { Text(stringResource(R.string.cancel)) }
                }
            }
        })
    }
}

@Composable
fun FriendScreen(
    friend: Friend?, state: SocialState, busy: Boolean, loadBadges: suspend (String) -> Set<String>?,
    onBack: () -> Unit, onChallenge: () -> Unit, onRemove: () -> Unit,
) = Screen(friend?.name.orEmpty(), onBack) {
    val me = state.me?.uid
    if (friend == null || me == null) return@Screen
    var asking by rememberSaveable { mutableStateOf(false) }
    val badges by produceState<Set<String>?>(null, friend.uid) { value = loadBadges(friend.uid) }
    val r = recordAgainst(friend.uid, me, state.challenges, state.nowMs)
    Panel {
        Text(stringResource(R.string.head_to_head), Modifier.padding(bottom = 14.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth()) {
            Stat(stringResource(R.string.your_wins), number(r.wins), Modifier.weight(1f))
            Stat(stringResource(R.string.their_wins), number(r.losses), Modifier.weight(1f))
            Stat(stringResource(R.string.draws), number(r.draws), Modifier.weight(1f))
        }
    }
    BigButton(stringResource(R.string.challenge_friend, friend.name), onChallenge, icon = R.drawable.ic_trophy)
    badges?.takeIf { it.isNotEmpty() }?.let { earned ->
        Section(stringResource(R.string.achievements))
        AchievementGrid(evaluate(Stats(), earned).filter { it.unlocked })
    }
    TextButton({ asking = true }, Modifier.fillMaxWidth(), enabled = !busy) {
        Text(stringResource(R.string.remove_friend), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
    }
    if (asking) Confirm(
        stringResource(R.string.remove_friend_title, friend.name), stringResource(R.string.remove_friend_body),
        stringResource(R.string.remove_friend), { asking = false }, onRemove,
    )
}

@Composable
fun Confirm(title: String, body: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismiss, title = { Text(title) }, text = { Text(body) },
    confirmButton = { TextButton({ onDismiss(); onConfirm() }) { Text(action, color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
)
