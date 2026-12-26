<p align="center"><img src="docs/banner.png" alt="StepDuel: a step tracker built around challenging your friends"></p>

<p align="center">
  <a href="https://github.com/xScropy/StepDuel/releases/latest"><img src="https://img.shields.io/github/v/release/xScropy/StepDuel?style=flat-square&label=release" alt="Latest release"></a>
  <a href="https://github.com/xScropy/StepDuel/releases"><img src="https://img.shields.io/github/downloads/xScropy/StepDuel/total?style=flat-square" alt="Downloads"></a>
  <img src="https://img.shields.io/badge/platform-Android%208+-444?style=flat-square" alt="Platform: Android 8+">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-444?style=flat-square" alt="License: MIT"></a>
  <a href="https://github.com/xScropy/StepDuel"><img src="https://img.shields.io/github/stars/xScropy/StepDuel?style=flat-square" alt="Stars"></a>
</p>

<p align="center">
  <a href="#install">Download</a> ·
  <a href="#features">Features</a> ·
  <a href="#screenshots">Screenshots</a> ·
  <a href="#how-counting-works">How counting works</a> ·
  <a href="#build-from-source">Build</a> ·
  <a href="README.ar.md">العربية</a>
</p>

# StepDuel

Walking more is easier when someone is ahead of you. StepDuel counts your steps all day and turns them into duels and races with friends.

## Features

### Compete
- **Duels.** One friend, one day, a weekend or a week. Most steps or most kilometres wins.
- **Races.** Up to 10 players. First to a step or distance target wins, with a time limit you choose.
- Start now or tomorrow, and ask for a **rematch** with one tap.
- **You vs yesterday**, so there is a race even on days with no challenge.
- Notifications when someone overtakes you, and when you win or lose.
- Add friends with a short code, and see your record against each of them.

### Track
- **Counts by itself.** Steps are recorded all day with the app closed. There is no session to start.
- **Finds your walks** and shows their distance, speed and pace.
- Daily goal, streaks, steps by hour, and weekly and monthly charts with your average and best day.
- **15 achievements**, from your first win to a kilometre in under 10 minutes.
- **Optional GPS walk** for live pace, with pause. If the GPS is weak, distance is estimated from your steps.

### Respectful
- Works without signing in. An account is only for challenges with friends.
- Routes are never saved and your location never leaves the phone.
- Delete your account and its data from inside the app.
- **Light and dark**, in English and Arabic.

## Screenshots

**Light**

<p align="center">
  <img src="docs/screenshots/challenges.png" alt="Challenges" width="195">
  <img src="docs/screenshots/today.png" alt="Today" width="195">
  <img src="docs/screenshots/race.png" alt="A race" width="195">
  <img src="docs/screenshots/won.png" alt="A finished duel" width="195">
</p>

**Dark**

<p align="center">
  <img src="docs/screenshots/challenges-dark.png" alt="Challenges, dark" width="195">
  <img src="docs/screenshots/today-dark.png" alt="Today with the goal reached, dark" width="195">
  <img src="docs/screenshots/welcome-dark.png" alt="First screen, dark" width="195">
</p>

<details>
<summary><b>More screens</b></summary>
<br>

<p align="center">
  <img src="docs/screenshots/new-challenge.png" alt="New challenge" width="195">
  <img src="docs/screenshots/friends.png" alt="Friends" width="195">
  <img src="docs/screenshots/achievements.png" alt="Achievements" width="195">
  <img src="docs/screenshots/history.png" alt="History" width="195">
</p>

<p align="center">
  <img src="docs/screenshots/live.png" alt="Live GPS walk" width="195">
  <img src="docs/screenshots/profile.png" alt="Profile and settings" width="195">
  <img src="docs/screenshots/welcome.png" alt="First screen" width="195">
</p>

</details>

<p align="center"><sub>Screens show sample data.</sub></p>

## Install

Download the APK from the [latest release](https://github.com/xScropy/StepDuel/releases/latest) and open it on your phone. You need Android 8 or newer with Google Play services.

## How counting works

Google's on-device [Recording API](https://developer.android.com/health-and-fitness/recording-api) is the reference. The phone's own step sensor drives the live number while you walk, and fills in if the recorder stops working. The two are never added together.

Challenge steps are reported by each player's phone. [Firestore rules](firestore.rules) make sure players can only write their own steps, never lower them, and never report more than a person can walk.

## Build from source

You need JDK 17 or newer and Android SDK 37.2.

```
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Friend challenges need your own Firebase project. Everything else works without one.

1. Create a Firebase project and add an Android app with the package name `app.stepduel` and your signing key's SHA-1.
2. Turn on Google sign-in and create a Firestore database.
3. Publish `firestore.rules`.
4. Save `google-services.json` in `app/`.

To test the rules, copy `firestore.rules` into `firebase-tests/`, then run `npm install` and `npm test` there.

On Windows, a long project path can break the Android build tools. Set `stepduel.buildRoot` in `local.properties` to a short folder on the same drive.

## Contributing

Bug reports and ideas are welcome in [Issues](https://github.com/xScropy/StepDuel/issues). For code, open a pull request that does one thing and says how you tested it.

If this is useful to you, a star helps other people find it.

## License

[MIT](LICENSE) © xScropy
