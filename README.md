# StepDuel

An Android step tracker built around challenging your friends. English and Arabic.

**[Download the latest APK](https://github.com/xScropy/StepDuel/releases/latest)** (Android 8 or newer, with Google Play services)

<p>
  <img src="docs/challenges.png" width="230" alt="Challenges screen with a duel scoreboard and a race">
  <img src="docs/challenges-dark.png" width="230" alt="Challenges screen in dark theme">
  <img src="docs/challenges-ar.png" width="230" alt="Challenges screen in Arabic">
</p>

*Screens show sample data.*

## What it does

- **Counts steps all day**, with the app closed. No session to start.
- **Finds your walks** by itself and shows their distance, speed and pace.
- **Duels:** one friend, one day, a weekend or a week. Most steps wins.
- **Races:** up to 10 players. First to a step or distance target wins.
- **You vs yesterday**, streaks, 15 achievements, weekly and monthly history.
- **Optional GPS walk** for live pace. Routes are never saved, and your location never leaves the phone.

## How counting works

Google's on-device [Recording API](https://developer.android.com/health-and-fitness/recording-api) is the reference. The phone's own step sensor drives the live number while you walk, and fills in if the recorder stops working. The two are never added together.

Challenge steps are reported by each player's phone. [Firestore rules](firestore.rules) make sure players can only write their own steps, never lower them, and never report more than a person can walk.

## Build it yourself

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
