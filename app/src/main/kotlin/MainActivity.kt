package app.stepduel

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.stepduel.achievements.achievements
import app.stepduel.steps.SourceStatus
import app.stepduel.ui.AchievementsScreen
import app.stepduel.ui.ChallengeScreen
import app.stepduel.ui.ChallengesScreen
import app.stepduel.ui.FriendScreen
import app.stepduel.ui.FriendsScreen
import app.stepduel.ui.HistoryScreen
import app.stepduel.ui.LiveWalkScreen
import app.stepduel.ui.NewChallengeScreen
import app.stepduel.ui.Onboarding
import app.stepduel.ui.ProfileScreen
import app.stepduel.ui.SocialViewModel
import app.stepduel.ui.StepDuelTheme
import app.stepduel.ui.StepsViewModel
import app.stepduel.ui.TodayScreen
import app.stepduel.ui.WalkScreen
import app.stepduel.ui.achievementTitle
import app.stepduel.walk.WalkService
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { StepDuelTheme { Main() } }
    }

    private fun openSettings() =
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))

    private fun shareCode(code: String) = startActivity(
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, getString(R.string.share_text, code)), null,
        ),
    )

    @Composable
    private fun Main(steps: StepsViewModel = viewModel(), social: SocialViewModel = viewModel()) {
        val nav = rememberNavController()
        val route = nav.currentBackStackEntryAsState().value?.destination?.route
        val status by steps.status.collectAsStateWithLifecycle()
        val walk by WalkService.state.collectAsStateWithLifecycle()
        var blocked by rememberSaveable { mutableStateOf(false) }
        var skipped by rememberSaveable { mutableStateOf(false) }

        val askSteps = rememberLauncherForActivityResult(RequestPermission()) { granted ->
            // After a second refusal Android no longer shows the question.
            blocked = !granted && !shouldShowRequestPermissionRationale(Manifest.permission.ACTIVITY_RECOGNITION)
            steps.permissionChanged()
        }
        val allowSteps = { if (Build.VERSION.SDK_INT >= 29) askSteps.launch(Manifest.permission.ACTIVITY_RECOGNITION) }
        val askNotifications = rememberLauncherForActivityResult(RequestPermission()) {}
        val allowNotifications = { if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) }
        val askWalk = rememberLauncherForActivityResult(RequestMultiplePermissions()) { answers ->
            steps.permissionChanged()
            val canCount = app.stepduel.steps.hasStepPermission(this)
            if (canCount || answers[Manifest.permission.ACCESS_FINE_LOCATION] == true) WalkService.send(this, WalkService.START)
        }

        val snackbars = remember { SnackbarHostState() }
        var celebrated by remember { mutableStateOf<String?>(null) }
        val celebration = celebrated?.let { id -> achievements.firstOrNull { it.id == id } }
            ?.let { stringResource(R.string.achievement_unlocked, achievementTitle(it)) }
        LaunchedEffect(celebration) { if (celebration != null) { snackbars.showSnackbar(celebration); celebrated = null } }

        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle) {
            launch { social.messages.collect { snackbars.showSnackbar(getString(it)) } }
            launch { social.unlocked.collect { celebrated = it } }
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                launch { steps.keepFresh() }
                launch { social.keepReporting() }
            }
        }

        walk?.let {
            LiveWalkScreen(
                it, { WalkService.send(this, WalkService.PAUSE) }, { WalkService.send(this, WalkService.RESUME) },
                { WalkService.send(this, WalkService.STOP) },
            )
            return
        }
        if (status == SourceStatus.NEEDS_PERMISSION && !skipped) {
            Onboarding(blocked, allowSteps, ::openSettings) { skipped = true }
            return
        }
        Scaffold(
            Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(snackbars) },
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    for (tab in Tab.entries) NavigationBarItem(
                        selected = route == tab.name || route in tab.children,
                        onClick = { nav.openTab(tab) },
                        icon = { Icon(painterResource(tab.icon), null) },
                        label = { Text(stringResource(tab.label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            },
        ) { padding ->
            val online by social.state.collectAsStateWithLifecycle()
            val busy by social.busy.collectAsStateWithLifecycle()
            val earned by social.achievements.collectAsStateWithLifecycle()
            val back: () -> Unit = { nav.popBackStack() }
            val signIn = { social.signIn(this) }
            NavHost(
                nav, Tab.Challenges.name, Modifier.padding(padding),
                enterTransition = { fadeIn() }, exitTransition = { fadeOut() },
            ) {
                composable(Tab.Challenges.name) {
                    val ghost by steps.ghost.collectAsStateWithLifecycle()
                    ChallengesScreen(
                        online, ghost, busy, signIn, { nav.navigate("new/-") }, { nav.navigate("challenge/${it.id}") },
                    ) { c, yes -> social.answer(c, yes); if (yes) allowNotifications() }
                }
                composable("challenge/{id}") { entry ->
                    val c = online.challenges.firstOrNull { it.id == entry.arguments?.getString("id") }
                    ChallengeScreen(c, online, busy, back, { yes -> c?.let { social.answer(it, yes) }; if (yes) allowNotifications() }) {
                        nav.navigate("new/" + c?.players.orEmpty().filter { it != online.me?.uid }.joinToString(","))
                    }
                }
                composable("new/{uids}") { entry ->
                    val chosen = entry.arguments?.getString("uids").orEmpty().split(",").toSet()
                    NewChallengeScreen(
                        online.friends, chosen.intersect(online.friends.map { it.uid }.toSet()), busy, back, { nav.openTab(Tab.Friends) },
                    ) { kind, metric, target, window, rivals ->
                        social.create(kind, metric, target, window, rivals) {
                            allowNotifications(); nav.popBackStack(Tab.Challenges.name, false)
                        }
                    }
                }
                composable(Tab.Today.name) {
                    val state by steps.todayState.collectAsStateWithLifecycle()
                    TodayScreen(state, status, blocked, allowSteps, ::openSettings, { nav.navigate("history") }, steps::refresh)
                }
                composable("history") {
                    val state by steps.historyState.collectAsStateWithLifecycle()
                    HistoryScreen(state, back, steps::showMonthly, steps::movePeriod)
                }
                composable(Tab.Walk.name) {
                    val walks by steps.walks.collectAsStateWithLifecycle()
                    WalkScreen(walks) {
                        askWalk.launch(
                            buildList {
                                add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
                                if (Build.VERSION.SDK_INT >= 29) add(Manifest.permission.ACTIVITY_RECOGNITION)
                                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                            }.toTypedArray(),
                        )
                    }
                }
                composable(Tab.Friends.name) {
                    FriendsScreen(
                        online, busy, signIn, ::shareCode, social::addFriend, social::accept, social::removeRequest,
                    ) { nav.navigate("friend/${it.uid}") }
                }
                composable("friend/{uid}") { entry ->
                    val friend = online.friends.firstOrNull { it.uid == entry.arguments?.getString("uid") }
                    FriendScreen(friend, online, busy, social::badgesOf, back, { nav.navigate("new/${friend?.uid}") }) {
                        friend?.let { social.removeFriend(it.uid, back) }
                    }
                }
                composable(Tab.Profile.name) {
                    val settings by steps.settings.collectAsStateWithLifecycle()
                    ProfileScreen(
                        settings, online, earned?.first.orEmpty(), busy, steps::setGoal, steps::setHeight, { nav.navigate("achievements") },
                        signIn, social::signOut, { social.deleteAccount(this@MainActivity) },
                    )
                }
                composable("achievements") { AchievementsScreen(earned?.first.orEmpty(), back) }
            }
        }
    }
}

private fun NavHostController.openTab(tab: Tab) = navigate(tab.name) {
    popUpTo(graph.startDestinationId) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

private enum class Tab(@StringRes val label: Int, @DrawableRes val icon: Int, vararg val children: String) {
    Challenges(R.string.nav_challenges, R.drawable.ic_trophy, "challenge/{id}", "new/{uids}"),
    Today(R.string.tab_today, R.drawable.ic_today, "history"),
    Walk(R.string.tab_walk, R.drawable.ic_walk),
    Friends(R.string.tab_friends, R.drawable.ic_group, "friend/{uid}"),
    Profile(R.string.tab_profile, R.drawable.ic_profile, "achievements"),
}
