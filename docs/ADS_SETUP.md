# Unity Ads + AdMob via LevelPlay (Android)

This app requests Unity Ads and AdMob demand through Unity LevelPlay mediation.
The Android build includes LevelPlay plus an adapter and network SDK for each
ad source. Adding the standalone network SDK by itself does not connect it to
LevelPlay.

## Project-side dependencies

`app/build.gradle.kts` pins LevelPlay 8.6, Unity Ads adapter 4.3.64 / Unity Ads
SDK 4.16.6, and AdMob adapter 4.3.51 / Google Mobile Ads SDK 24.3.0. The AdMob
adapter's 4.3.51 release supports LevelPlay 8.6.0. These are intentionally on
the 4.x adapter line; do not upgrade adapters to 5.x without also upgrading
LevelPlay to 9.x and migrating the app's ad APIs.

Debug builds use Google's demo AdMob App ID
`ca-app-pub-3940256099942544~3347511713`. Release builds must provide the real
App ID with `-PADMOB_APP_ID=ca-app-pub-...~...` or the `ADMOB_APP_ID`
environment variable; the Gradle build rejects a release build if the demo ID
is still in use. Ad unit IDs are configured in the LevelPlay dashboard, not in
this Android code. Google's sample banner/interstitial/rewarded unit IDs are
for standalone AdMob testing only; for LevelPlay mediation, configure your own
AdMob units and register test devices in AdMob and LevelPlay.

## Dashboard setup required for real inventory

1. In Unity Ads/LevelPlay, register the Android app with package name
   `com.ultrahacker.heynoob` and select **Unity LevelPlay** as the mediation
   partner.
2. Add/activate Unity Ads as a network in the LevelPlay app, complete the
   Unity network credentials/automatic setup, and enable the formats you use:
   rewarded video, interstitial, and banner.
3. Add AdMob as another network in LevelPlay. Link the AdMob account, then
   configure its real App ID and account-owned banner, interstitial, and
   rewarded ad-unit IDs for this Android app. Register the test device with
   AdMob and use LevelPlay's test-device tools to test the mediated source.
   Google's sample ad-unit IDs test standalone AdMob, not the whole LevelPlay
   mediation setup. Never click live ads while testing.
4. Confirm the LevelPlay App Key in `HeyNoobApp.LEVELPLAY_APP_KEY` matches the
   app configured in the dashboard.
5. Create these exact LevelPlay placements, or update the constants in the
   matching manager and the dashboard together:
   - `Rewarded_Coins`
   - `Rewarded_Life`
   - `Interstitial_Main`
   - `Banner_Bottom`
6. Use LevelPlay's test tools/test device before production and confirm both
   network adapters are reported as verified. Ads are preloaded only after the
   SDK initialization-success callback. Watch Logcat for `LevelPlay SDK
   initialized`, `LevelPlay rewarded ad is ready`, or the no-fill/load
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

Unity Game IDs, AdMob App/ad-unit IDs, network credentials, bidding/waterfall
setup, and inventory are configured in the Unity/LevelPlay and AdMob dashboards;
they cannot be supplied by Gradle dependencies. A successful build alone does
not guarantee an ad fill. Do not publish a build with the Google demo App ID;
set the real AdMob App ID using `-PADMOB_APP_ID=...` or `ADMOB_APP_ID`.
