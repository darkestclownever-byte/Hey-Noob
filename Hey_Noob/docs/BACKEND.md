# Backend contract

The app talks to two logical services over HTTPS. You can host them together.
Both are authoritative for security decisions; the client only presents tokens
and verifies integrity of what it downloads.

## 1. License service

### `POST /v1/token`
Issues a short-lived bearer token used to authorize content downloads.

Request:
```json
{ "deviceId": "<sha256 fingerprint>", "integrity": "SIGNED_PRODUCTION", "build": "1.0.0" }
```

Response `200`:
```json
{ "token": "<opaque-jwt>", "expiresAt": 1737000000000 }
```

Responsibilities:
* Rate-limit per `deviceId`.
* Decide entitlements (free vs premium/VIP) — encode them in the token claims.
* Reject known-bad integrity levels if you choose to enforce.
* Sign the token with a server-only secret. **Never** ship that secret.

Errors: `403` (denied) → client emits `DownloadEvent.LicenseDenied`.

## 1a. Play Integrity setup (license service, implemented)

The `/v1/token` endpoint above is **already implemented** as a Firebase
Cloud Function in `functions/index.js`, deployed to the existing
`hey--noob` Firebase project. It checks the local signature report AND
(once enabled) a Play Integrity verdict before issuing a token.

**One-time setup, in order:**

1. **Link Play Console to this Firebase/GCP project** (only needed once the
   app has a Play Console listing): Play Console → your app → *Setup* →
   *API access* → link the `hey--noob` Google Cloud project.
2. **Enable the Play Integrity API** for the project: Google Cloud Console
   → APIs & Services → Library → search "Play Integrity API" → Enable.
3. **Grant the function's service account permission** to call it: in Play
   Console → API access, find the "Firebase Admin SDK" / App Engine default
   service account (usually `hey--noob@appspot.gserviceaccount.com`) and
   grant it at least "View app information (read-only)" access — that's
   what lets it decode integrity tokens for this app.
4. **Set the license-signing secret** (this is separate from Play
   Integrity — it's what signs the short-lived tokens this function
   hands back to the app):
   ```
   cd functions
   firebase functions:secrets:set LICENSE_SECRET
   ```
   Paste any long random string when prompted (e.g. `openssl rand -hex 32`).
5. **Deploy:**
   ```
   cd functions
   npm install
   firebase deploy --only functions:licenseToken
   ```
   The CLI prints the live URL — confirm it matches (or update) the
   `LICENSE_URL` constant in `LicenseClient.kt`. The default shape for this
   project is `https://us-central1-hey--noob.cloudfunctions.net/licenseToken`.

**Rollout note:** `REQUIRE_PLAY_INTEGRITY` in `functions/index.js` starts as
`false` — the function *logs* every verdict (check with
`firebase functions:log`) but doesn't block anyone on it yet. Watch the
logs for a few days across real devices; once you see clean `PLAY_RECOGNIZED`
verdicts for legitimate traffic, flip it to `true` to actually enforce it.

## 1b. Email verification (client-side, implemented — no backend needed)

New email/password sign-ups already get a verification email automatically
via Firebase Auth's built-in `sendEmailVerification()` — no Cloud Function
or server code required for this one. Two optional console checks:

- **Authentication → Sign-in method**: confirm *Email/Password* is enabled
  (it must be, for existing accounts to have been created, but worth a
  glance).
- **Authentication → Templates → Email address verification**: customize
  the sender name / subject / body here if you don't want the default
  Firebase wording and `noreply@hey--noob.firebaseapp.com` sender shown to
  players.

That's the entire setup — the app-side logic (send-on-signup, resend button,
banner) already ships; see `docs/SECURITY.md` §8b.

## 2. Content service

### `GET /v1/manifest.json`  (Bearer token required)
Lists downloadable packs. Shape matches `network.Manifest`:
```json
{
  "schemaVersion": 1,
  "generatedAtMs": 1737000000000,
  "packs": [
    {
      "id": "world_03",
      "title": "World 3",
      "url": "https://content.yourhost/packs/world_03.hnpack",
      "sizeBytes": 25248,
      "sha256": "fce41022f09e...",
      "version": 1,
      "kind": "levels",
      "premium": true
    }
  ]
}
```

### `GET /packs/{id}.hnpack`  (Bearer token required, supports `Range`)
Serves the pack bytes. **Must** honor HTTP `Range` requests so the client can
resume interrupted downloads. Return `206 Partial Content` for ranged requests,
`200` otherwise.

Server responsibilities:
* Enforce `premium` packs against the token's entitlements (defense in depth —
  the client also hides them, but the server is the gate).
* Keep `sha256` in the manifest exact; the client refuses any pack whose hash
  doesn't match.

Generate packs + manifest with:
```
python3 scripts/pack_levels.py --base-url https://content.yourhost/packs
```

## 3. Optional live-ops (future)

The client ships interfaces (`live/LiveOpsHooks.kt`) but no implementation, so
you can add these incrementally:

* **Leaderboards** — `POST /v1/leaderboard/{levelId}` (submit), `GET` (top N).
  Validate times server-side; never trust client-reported times blindly.
* **Daily rewards** — `POST /v1/daily/claim` with server-side streak tracking.
* **Daily challenge** — server picks the seed for a date; client renders it.
* **Battle pass / events / seasonal** — server-driven config + XP.
* **Cloud save** — `CloudSaveProvider` push/pull with server-side conflict
  resolution (default strategy: keep furthest progress).

## 4. Purchases (future)

Google Play Billing purchases (`billing/BillingManager.kt`) should be validated
on your backend using the Play Developer API before granting consumable rewards
(coins) or durable entitlements (remove-ads, VIP, premium levels). The client
only forwards the purchase token.
