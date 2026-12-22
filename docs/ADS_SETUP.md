# Direct Google Mobile Ads configuration

The app currently requests ads directly from Google Mobile Ads. Unity LevelPlay
initialization and placements remain disabled. All build variants use the
configured real AdMob App ID and the production ad-unit IDs below; use a
separate test build/configuration before testing ad interactions to avoid
accidental production impressions or invalid clicks.

## Configured AdMob IDs

| Format | AdMob ID |
| --- | --- |
| App ID | `ca-app-pub-4941779597688921~2827645057` |
| Banner | `ca-app-pub-4941779597688921/4620120750` |
| Interstitial | `ca-app-pub-4941779597688921/7660896262` |
| Rewarded | `ca-app-pub-4941779597688921/8674915833` |

The new IDs have been copied into the app, but their serving/activation status
has not been independently verified. Confirm each unit is active in the new
AdMob account before expecting live delivery. The publisher line is updated in
both the repository-root and Firebase Hosting `app-ads.txt`; verify the
published domain and AdMob seller matching separately.

## Child audience and ad content rating

The Play Store rating is reported as Everyone and the declared audience
includes children. Before initializing Google Mobile Ads, the app caps ad
content at G and sets the child-directed request tag to true on all ad requests.
This conservative setting applies child-directed treatment to older users too,
unless age-aware ad handling is added later. Keep the Play Console content
rating and target-audience declarations accurate, use a Google Mobile Ads SDK
version approved for the Families policy,
and review AdMob blocking controls/creative reports. The request cap reduces
higher-rated inventory but cannot by itself guarantee every served creative is
appropriate or resolve an account-side policy finding.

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
