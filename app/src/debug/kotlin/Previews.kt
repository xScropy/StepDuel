package app.stepduel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.stepduel.achievements.Stats
import app.stepduel.achievements.evaluate
import app.stepduel.challenges.Challenge
import app.stepduel.challenges.Kind
import app.stepduel.challenges.Metric
import app.stepduel.challenges.Progress
import app.stepduel.data.Settings
import app.stepduel.data.WalkRow
import app.stepduel.friends.Friend
import app.stepduel.friends.FriendRequest
import app.stepduel.friends.Me
import app.stepduel.steps.FoundWalk
import app.stepduel.steps.HOUR_MS
import app.stepduel.steps.SourceStatus
import app.stepduel.steps.Totals
import app.stepduel.steps.summarize
import app.stepduel.walk.WalkState
import java.time.LocalDate

/** Sample data for checking the design without a phone. Never part of the shared APK. */
private const val NOW = 1_798_000_000_000L
private const val PHONE = "spec:width=411dp,height=891dp"
private const val TALL = "spec:width=411dp,height=1500dp"

@Preview(name = "en", device = TALL, locale = "en")
@Preview(name = "ar", device = TALL, locale = "ar")
private annotation class Both

@Composable
private fun Frame(dark: Boolean = false, content: @Composable () -> Unit) = StepDuelTheme(dark) {
    Box(Modifier.background(MaterialTheme.colorScheme.background)) { content() }
}

private val duel = Challenge(
    "1", Kind.DUEL, Metric.STEPS, null, NOW - 20 * HOUR_MS, NOW + 4 * HOUR_MS, "me", listOf("me", "s"), mapOf("me" to "Me", "s" to "Sara"),
    setOf("me", "s"), progress = mapOf("me" to Progress(8_214, null, NOW), "s" to Progress(7_390, null, NOW)),
)
private val race = Challenge(
    "2", Kind.RACE, Metric.STEPS, 50_000, NOW - 70 * HOUR_MS, NOW + 98 * HOUR_MS, "o", listOf("me", "s", "o", "n"),
    mapOf("me" to "Me", "s" to "Sara", "o" to "Omar", "n" to "Nour"), setOf("me", "s", "o"),
    progress = mapOf("me" to Progress(24_870, null, NOW), "s" to Progress(21_300, null, NOW), "o" to Progress(31_050, null, NOW)),
)
private val invite = race.copy(id = "3", accepted = setOf("o"), target = 100_000, progress = emptyMap(), startMs = NOW + 9 * HOUR_MS)
private val won = duel.copy(
    id = "4", startMs = NOW - 80 * HOUR_MS, endMs = NOW - 56 * HOUR_MS,
    progress = mapOf("me" to Progress(9_800, null, NOW), "s" to Progress(9_100, null, NOW)),
)
private val social = SocialState(
    true, false, Me("me", "Rana"), "K7WPX4", listOf(Friend("s", "Sara"), Friend("o", "Omar"), Friend("n", "Nour")),
    listOf(FriendRequest("r", Friend("h", "Hana"), Friend("me", "Rana"))), listOf(duel, race, invite, won), NOW,
)
private val hours = listOf(0, 0, 0, 0, 0, 0, 120, 860, 1_430, 320, 210, 540, 980, 410, 150, 260, 730, 1_640, 564, 0, 0, 0, 0, 0)
private val found = listOf(
    FoundWalk(NOW - 9 * HOUR_MS, NOW - 9 * HOUR_MS + 1_380_000, 2_290, 1_850.0, 1.34),
    FoundWalk(NOW - HOUR_MS, NOW - HOUR_MS + 1_200_000, 2_104, 1_730.0, 1.44),
)
private val earned = evaluate(Stats(12_400, 5, 184_000, 131_000.0, 2, 2, 0, 640_000), emptySet())

@Both @Composable
fun ChallengesPreview() = Frame { ChallengesScreen(social, Ghost(8_214, 6_950, 9_300), false, {}, {}, {}) { _, _ -> } }

@Preview(device = TALL, locale = "en") @Composable
fun ChallengesDarkPreview() = Frame(true) { ChallengesScreen(social, Ghost(8_214, 6_950, 9_300), false, {}, {}, {}) { _, _ -> } }

@Preview(device = PHONE, locale = "ar") @Composable
fun OfflinePreview() = Frame { ChallengesScreen(SocialState(false), Ghost(1_200, 1_950, 9_300), false, {}, {}, {}) { _, _ -> } }

@Both @Composable
fun TodayPreview() = Frame {
    TodayScreen(TodayState(8_214, 10_000, Totals(8_214, 5_870.0, 64), hours, 4, 1.38, found), SourceStatus.READY, false, {}, {}, {}, {})
}

@Both @Composable
fun HistoryPreview() = Frame {
    val today = LocalDate.of(2026, 12, 22)
    val start = LocalDate.of(2026, 12, 19)
    val byDay = listOf(9_300, 11_250, 6_400, 8_214).mapIndexed { i, s -> start.plusDays(i.toLong()) to s }.toMap()
    val end = start.plusDays(7)
    HistoryScreen(
        HistoryState(false, start, end, today, List(7) { byDay[start.plusDays(it.toLong())] ?: 0 }, summarize(byDay, start, end, start, today), 10_000),
        {}, {}, {},
    )
}

@Both @Composable
fun NewChallengePreview() = Frame { NewChallengeScreen(social.friends, setOf("s", "o"), false, {}, {}) { _, _, _, _, _ -> } }

@Preview(device = TALL, locale = "ar") @Composable
fun ChallengePreview() = Frame { ChallengeScreen(race, social, false, {}, {}, {}) }

@Both @Composable
fun FriendsPreview() = Frame { FriendsScreen(social, false, {}, {}, { _, _ -> }, {}, {}, {}) }

@Both @Composable
fun ProfilePreview() = Frame { ProfileScreen(Settings(10_000, 170, null, null, emptySet()), social, earned, false, {}, {}, {}, {}, {}, {}) }

@Preview(device = TALL, locale = "ar") @Composable
fun AchievementsPreview() = Frame { AchievementsScreen(earned) {} }

@Preview(device = PHONE, locale = "en") @Composable
fun LiveWalkPreview() = Frame { LiveWalkScreen(WalkState(true, 1_394_000, 2_310.0, 3_120, 1.62, false), {}, {}, {}) }

@Preview(device = PHONE, locale = "ar") @Composable
fun LiveWalkPausedPreview() = Frame(true) { LiveWalkScreen(WalkState(false, 1_394_000, 2_310.0, 3_120, null, true), {}, {}, {}) }

@Both @Composable
fun WalkPreview() = Frame {
    WalkScreen(listOf(WalkRow(1, NOW, 1_920_000, 3_050.0, 4_100, 612_000, false), WalkRow(2, NOW - 40 * HOUR_MS, 1_100_000, 1_480.0, 2_050, null, true))) {}
}

@Preview(device = PHONE, locale = "ar") @Preview(device = PHONE, locale = "en") @Composable
fun OnboardingPreview() = Frame { Onboarding(false, {}, {}, {}) }

@Preview(device = PHONE, locale = "ar") @Composable
fun OnboardingDarkPreview() = Frame(true) { Onboarding(false, {}, {}, {}) }

@Preview(device = TALL, locale = "ar") @Composable
fun TodayDarkPreview() = Frame(true) {
    TodayScreen(TodayState(10_640, 10_000, Totals(10_640, 7_580.0, 82), hours, 5, 1.38, found), SourceStatus.READY, false, {}, {}, {}, {})
}

@Preview(device = PHONE, locale = "ar") @Composable
fun WonPreview() = Frame { ChallengeScreen(won, social, false, {}, {}, {}) }
