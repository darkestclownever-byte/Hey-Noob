# Unity Ads via LevelPlay (Android)

This app displays Unity Ads through Unity LevelPlay mediation. The Android build
must include both the LevelPlay SDK and the Unity Ads adapter; including only
`com.unity3d.ads:unity-ads` does not connect Unity Ads to LevelPlay.

## Project-side dependencies

`app/build.gradle.kts` pins the LevelPlay 8.6 SDK, Unity Ads adapter 4.3.64 and
Unity Ads SDK 4.16.6. The adapter version is intentionally from the 4.x line,
which keeps compatibility with the app's existing IronSource-style LevelPlay
API. Do not upgrade to adapter 5.x without also upgrading LevelPlay to 9.x and
migrating the app's ad APIs.

## Dashboard setup required for real inventory

1. In Unity Ads/LevelPlay, register the Android app with package name
   `com.ultrahacker.heynoob` and select **Unity LevelPlay** as the mediation
   partner.
2. Add/activate Unity Ads as a network in the LevelPlay app, complete the
   Unity network credentials/automatic setup, and enable the formats you use:
   rewarded video and interstitial. Do not rely on the Unity Ads SDK alone.
3. Confirm the LevelPlay App Key in `HeyNoobApp.LEVELPLAY_APP_KEY` matches the
   app configured in the dashboard.
4. Create these exact LevelPlay placements, or update the constants in the
   matching manager and the dashboard together:
   - `Rewarded_Coins`
   - `Rewarded_Life`
   - `Interstitial_Main`
   - `Banner_Bottom`
5. Use LevelPlay's test tools/test device before production and confirm the
   Unity Ads adapter is reported as verified. Ads are preloaded only after the
   SDK initialization-success callback. Watch Logcat for `LevelPlay SDK
   initialized`, `Unity/LevelPlay rewarded ad is ready`, or the no-fill/load
   failure messages to identify whether initialization or inventory is failing.

## When ads are expected

- Rewarded: only after tapping an explicit Watch Ad button (Shop/Daily Reward,
  or extra life on Game Over). If no ad is cached, the app waits up to 20
  seconds for LevelPlay to report it ready; on no-fill/timeout it shows an
  unavailable message and allows another attempt.
- Interstitial: after every third level completion, provided Remove Ads is not
  enabled and an ad is ready.
- Banner: loaded in the Main Menu's reserved bottom strip, unless Remove Ads is
  active; it remains hidden when no banner fill is available.

The Unity Game ID, network credentials, bidding/waterfall setup, and inventory
are configured in the Unity/LevelPlay dashboards; they cannot be supplied by a
Gradle dependency. A successful build alone does not guarantee an ad fill.
