# Direct Google Mobile Ads configuration

The app currently requests ads directly from Google Mobile Ads. Unity LevelPlay
initialization and placements remain disabled. All build variants use the
configured real AdMob App ID and the production ad-unit IDs below; use a
separate test build/configuration before testing ad interactions to avoid
accidental production impressions or invalid clicks.

## Configured AdMob IDs

| Format | AdMob ID |
| --- | --- |
| App ID | `ca-app-pub-3901036071374593~9152353247` |
| Banner | `ca-app-pub-3901036071374593/2325741318` |
| Interstitial | `ca-app-pub-3901036071374593/9960756624` |
| Rewarded | `ca-app-pub-3901036071374593/5114879192` |

The supplied AdMob dashboard status for these three units was `0 active` / `0
enabled`. The IDs are configured in code, but that status means delivery is not
confirmed; enable/activate the units and verify the AdMob account before
expecting live ads. The reported `app-ads.txt` seller-details mismatch also
remains unresolved and should be checked separately.

## Current app behavior

- Google Mobile Ads is initialized from `HeyNoobApp`; rewarded and interstitial
  ads preload after initialization.
- Rewarded ads are requested only from the existing Watch Ad buttons. Reward
  claim flows remain user-confirmed.
- Interstitial ads are attempted after every third completed level unless
  Remove Ads is enabled. If inventory is not ready, the manager retries at a
  later level-completion threshold.
- A banner is requested on the Main Menu unless Remove Ads is enabled.
- The Game Over reward allows at most two claimed extra lives per fresh run.
- Existing LevelPlay manager source files/dependencies are retained for later
  re-enabling, but no active app startup, activity lifecycle, or ad placement
  invokes LevelPlay.

## Returning to LevelPlay mediation

Restore the LevelPlay managers and SDK initialization in `HeyNoobApp`, restore
LevelPlay lifecycle calls where required, and configure the matching placements
and networks in the LevelPlay dashboard. Verify app-ads.txt and test the
production units through Google's supported test-device procedures before
relying on live delivery.
