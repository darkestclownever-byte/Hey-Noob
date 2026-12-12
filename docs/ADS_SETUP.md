# Temporary direct Google Mobile Ads test mode

For the current troubleshooting build, the app does **not initialize or call
Unity LevelPlay**. The app requests Google Mobile Ads directly and all three
formats use Google's official Android test ad-unit IDs. These test ads do not
represent live inventory or validate the LevelPlay mediation configuration.

## Test IDs currently wired in the app

| Format | Google demo ad-unit ID |
| --- | --- |
| Banner | `ca-app-pub-3940256099942544/6300978111` |
| Interstitial | `ca-app-pub-3940256099942544/1033173712` |
| Rewarded | `ca-app-pub-3940256099942544/5224354917` |
| Debug App ID | `ca-app-pub-3940256099942544~3347511713` |

Debug builds use Google's demo App ID. Release variants retain the configured
real AdMob App ID (`ADMOB_APP_ID` / `-PADMOB_APP_ID`), while the ad managers
still use the Google demo ad-unit IDs. **Do not publish this temporary build**:
replace the demo ad-unit IDs with your own approved AdMob units before release.

## Current app behavior

- Google Mobile Ads is initialized from `HeyNoobApp`; rewarded and interstitial
  test ads preload after initialization.
- Rewarded ads are requested only from the existing Watch Ad buttons. Existing
  coin/life reward handling and unavailable/dismiss callbacks are retained.
- Interstitial test ads are shown after every third completed level unless
  Remove Ads is enabled.
- A Google test banner is requested on the Main Menu.
- Existing LevelPlay manager source files/dependencies are retained for later
  re-enabling, but no active app startup, activity lifecycle, or ad placement
  invokes LevelPlay in this test mode.

## Returning to LevelPlay mediation

Restore the LevelPlay managers and SDK initialization in `HeyNoobApp`, restore
LevelPlay lifecycle calls where required, and then restore your matching
LevelPlay placements/network setup. Remove Google demo ad-unit IDs and verify
the real AdMob App ID and your AdMob units in the LevelPlay dashboard. The
previously supplied AdMob units were reported as `0 active` / `0 enabled`, so
confirm they are enabled before relying on them for real mediated inventory.
