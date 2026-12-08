# Security model

The guiding principle: **the client is untrusted; the backend is authoritative.**
Client-side checks are tripwires that make tampering harder, but every
security-sensitive decision (licensing, entitlements, premium content, purchase
validation) is confirmed server-side.

## 1. Application signature validation

`SecurityManager.verifyOnStartup()` reads the installed signing certificate
(`GET_SIGNING_CERTIFICATES` on API 28+, `GET_SIGNATURES` below) and compares its
SHA-256 to pinned values:

```kotlin
private val EXPECTED_PROD_SHA256  = ByteArray(32)   // ← replace before shipping
private val EXPECTED_DEBUG_SHA256 = ByteArray(32)
```

Populate these from your keystore:
```
keytool -list -v -keystore upload.jks -alias upload | grep SHA256
```
If the signature can't be verified, `HeyNoobApp.onCreate` refuses to start.

> **Play App Signing note:** if you use Play App Signing, the delivered APK is
> re-signed with Google's key. Pin *that* certificate, or rely on the backend
> license check as the primary gate (recommended) and treat the local check as
> advisory.

## 2. Startup tripwire

`SecurityInitializer` (AndroidX App Startup) runs a fast signature sanity check
before the first Activity, without blocking cold start.

## 3. HTTPS-only networking

`res/xml/network_security_config.xml` forbids cleartext (except localhost /
emulator for testing). `ContentApi` supports **certificate pinning** — add your
production pins:
```kotlin
ContentApi.create(baseUrl = "https://content.yourhost", pins = listOf("sha256/AAAA..."))
```

## 4. License gating before any download

`DownloadManager.beginDownload` calls `SecurityManager.fetchLicenseToken()`
**before** touching the network. The token is issued by your backend
(`LicenseClient` → `POST /v1/token`) based on a device fingerprint + reported
integrity level. No token ⇒ no download. The signing secret that mints tokens
lives only on the server.

## 4b. Play Integrity API (device / app / account verdicts)

`PlayIntegrityManager.requestIntegrityToken()` requests a **Standard**
Integrity token from Google Play on-device, hashed to the device fingerprint
so it can't be replayed against a different request. `SecurityManager`
attaches this token to every license request as `playIntegrityToken`.

**Important — the client cannot verify this token.** It's an opaque,
encrypted blob. Verifying it requires a server-side call to Google's Play
Integrity decryption endpoint using service-account credentials, which
returns three verdicts:

- `appIntegrity` — is this genuinely your APK, from Play, unmodified?
- `deviceIntegrity` — is this a real, unmodified, Play-certified device
  (rules out most rooted devices and basic emulators)?
- `accountDetails` — does the Play Store account have a license for the app?

The backend should treat a **missing** token (client offline, no Play
Services, etc.) differently from a **failing** verdict — don't hard-block
legitimate users with flaky connectivity, but do downgrade what they're
allowed to do (e.g. no leaderboard writes) until a token clears.

Before shipping:
- [ ] Set `PlayIntegrityManager.CLOUD_PROJECT_NUMBER` to the Google Cloud
      project number linked to this app (Play Console → App integrity →
      Play Integrity API).
- [ ] Implement server-side token decryption
      (`playintegrity.googleapis.com/v1/PACKAGE_NAME:decodeIntegrityToken`)
      in the `/v1/token` license endpoint, and only issue a license token
      once the verdicts pass your policy.

## 5. Content integrity verification

Every downloaded pack is verified against the manifest's SHA-256
(`IntegrityCheck.verifyFile`) **before** it is installed or extracted. A
mismatch deletes the partial file and aborts. The native engine also carries a
streaming SHA-256 (`hn_hash`) for verifying binary level packs.

## 6. Safe extraction

`ArchiveExtractor` rejects **Zip-Slip**: any entry whose canonical path escapes
the destination directory aborts the whole extraction.

## 7. No secrets in the client

There are no API secrets, signing keys or license secrets embedded in the app.
The client holds only short-lived bearer tokens issued by the backend. Premium
entitlements, purchase validation and leaderboard writes are all validated
server-side.

## 8. At-rest protection

Player progress and settings are stored with AndroidX Security
`EncryptedSharedPreferences` (AES-256-GCM). Android auto-backup is disabled for
these (`data_extraction_rules.xml`) so saves aren't silently exfiltrated.

## 8b. Email verification

New email/password accounts get a Firebase verification email immediately
after sign-up (`LoginActivity`); Google accounts skip this, since Google
already verified that address. Verification is currently **soft** — players
are not blocked from the game while unverified, since that would hurt
retention for a mechanic (traps, deaths) that's already punishing. Instead:

- `ProfileActivity` shows a persistent "verify your email" banner with a
  resend button until `FirebaseAuthManager.isEmailVerified` is true.
- The banner re-checks (`reloadUser()`) each time Profile opens, so it
  disappears as soon as the player has clicked the link.

If you later want *hard* gating (e.g. required before first cloud save sync,
or before redeeming purchases), gate it in the backend, not the client —
Firebase custom claims or a Cloud Function trigger on `onCreate`/email-verify
is the standard pattern; don't rely on the client-reported
`isEmailVerified` alone for anything security-sensitive, since it's just
read off the (client-cached) FirebaseUser object.

## 9. Graceful failure

Failed integrity, license or network checks surface as user-facing states
(`DownloadEvent.IntegrityFailed`, `LicenseDenied`, `NetworkFailed`) and never
crash the app or install unverified content.

---

### Pre-ship checklist

- [ ] Replace `EXPECTED_PROD_SHA256` / `EXPECTED_DEBUG_SHA256`.
- [ ] Set real `baseUrl` + certificate pins in `ContentApi`.
- [ ] Stand up the backend endpoints in [BACKEND.md](BACKEND.md).
- [ ] Verify `usesCleartextTraffic="false"` in the manifest.
- [ ] Confirm ProGuard keeps JNI + serialization classes (`proguard-rules.pro`).
- [ ] Set `PlayIntegrityManager.CLOUD_PROJECT_NUMBER` (see §4b). ✅ done —
      set to 415003410558 (hey--noob project number).
- [x] Implement server-side Play Integrity token decryption + verdict policy
      in the `/v1/token` endpoint (see §4b) — live in `functions/index.js`,
      deployed as a Firebase Cloud Function. Still needs the Play
      Console → API access linking step (one-time, manual, see
      `docs/BACKEND.md` §1a) before verdicts will resolve as real instead
      of `decode_error`, and `REQUIRE_PLAY_INTEGRITY` is deliberately left
      `false` until you've watched real traffic pass in the logs.
- [x] Decide whether email verification stays soft (current default) or
      becomes a hard gate — kept soft; no backend gating needed since
      nothing currently depends on it being hard.
