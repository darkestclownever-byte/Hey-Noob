/**
 * Hey! Noob -- Cloud Functions entry point.
 *
 * This file merges two feature sets that were built in separate sessions
 * and both wrote to `functions/index.js`, which meant the second one
 * silently deleted the first: the license/Play Integrity backend
 * (licenseToken) and the leaderboard anti-cheat backend (submitLevelScore,
 * submitGlobalScore). Both now live here as clearly separated sections --
 * see each section's own header comment for its own deploy/setup notes.
 *
 * Deploy everything:
 *   cd functions && npm install
 *   firebase deploy --only functions
 *
 * Deploy just one function:
 *   firebase deploy --only functions:licenseToken
 *   firebase deploy --only functions:submitLevelScore
 */

const { onRequest, onCall, HttpsError } = require("firebase-functions/v2/https");
const { defineSecret } = require("firebase-functions/params");
const { google } = require("googleapis");
const crypto = require("crypto");
const logger = require("firebase-functions/logger");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const { PAR_TIME_MS } = require("./parTimes");

initializeApp();
const db = getFirestore();

// ================================================================
// License / Play Integrity backend
//
// Implements the `/v1/token` contract described in docs/BACKEND.md, called
// by the Android app's LicenseClient.kt before it allows any content
// download. This is also where Play Integrity verdicts get checked -- the
// app only *collects* the Play Integrity token on-device (see
// PlayIntegrityManager.kt); it can't verify it. Verification has to happen
// here, server-side, using a Google service-account credential.
//
// One-time setup (see docs/BACKEND.md "Play Integrity setup" section):
//   1. Play Console -> Setup -> API access -> link this Firebase/GCP project.
//   2. Grant the Cloud Functions default service account (or a dedicated
//      one) the "View app information" Play Console permission, and enable
//      the "Play Integrity API" in Google Cloud Console for this project.
//   3. Set the signing secret used for the license tokens this function
//      issues:
//        firebase functions:secrets:set LICENSE_SECRET
//      (any long random string -- this is NOT the Play Integrity key, it's
//      just what signs our own short-lived license tokens.)
// ================================================================

const LICENSE_SECRET = defineSecret("LICENSE_SECRET");

// Must match app/build.gradle.kts applicationId exactly.
const PACKAGE_NAME = "com.ultrahacker.heynoob";

const TOKEN_TTL_MS = 60 * 60 * 1000; // 1 hour

/**
 * Policy switch. While you're rolling this out, leave it false so that
 * devices without a usable Play Integrity token (offline, no Play Services,
 * pre-rollout app versions) aren't locked out of downloads -- you'll only
 * see rejection *logs*. Once you've confirmed real traffic passes cleanly
 * (check the logs for "integrity verdict" entries over a few days), flip
 * this to true to actually enforce it.
 */
const REQUIRE_PLAY_INTEGRITY = false;

/** Calls Google's Play Integrity decoding endpoint for this token. Throws
 *  on any failure -- callers should catch and treat as "no signal". */
async function decodePlayIntegrityToken(token) {
  const auth = new google.auth.GoogleAuth({
    scopes: ["https://www.googleapis.com/auth/playintegrity"],
  });
  const authClient = await auth.getClient();
  const playintegrity = google.playintegrity({ version: "v1", auth: authClient });
  const res = await playintegrity.v1.decodeIntegrityToken({
    packageName: PACKAGE_NAME,
    requestBody: { integrityToken: token },
  });
  return res.data.tokenPayloadExternal;
}

/** Reduces the raw Play Integrity payload to a pass/fail + reason. Keep
 *  this readable -- it's the actual anti-cheat policy for the game. */
function evaluateVerdict(payload) {
  if (!payload) return { ok: false, reason: "no_payload" };

  const appVerdict = payload.appIntegrity && payload.appIntegrity.appRecognitionVerdict;
  if (appVerdict && appVerdict !== "PLAY_RECOGNIZED") {
    // UNRECOGNIZED_VERSION / UNEVALUATED -- not our signed, Play-distributed build.
    return { ok: false, reason: `app:${appVerdict}` };
  }

  const deviceVerdicts =
    (payload.deviceIntegrity && payload.deviceIntegrity.deviceRecognitionVerdict) || [];
  if (deviceVerdicts.length === 0) {
    // Empty means the device failed every integrity check Google offers
    // (commonly: rooted, an unlocked bootloader, or a basic emulator).
    return { ok: false, reason: "device:UNRECOGNIZED" };
  }

  return { ok: true, reason: "pass" };
}

/** HMAC-signs a short-lived opaque license token. Not a JWT on purpose --
 *  the client never parses it, so there's no need for the extra header/claims
 *  overhead. Format: base64url(deviceId.expiresAt) + "." + hex hmac. */
function signLicenseToken(deviceId, secret) {
  const expiresAt = Date.now() + TOKEN_TTL_MS;
  const payload = `${deviceId}.${expiresAt}`;
  const sig = crypto.createHmac("sha256", secret).update(payload).digest("hex");
  const token = `${Buffer.from(payload).toString("base64url")}.${sig}`;
  return { token, expiresAt };
}

exports.licenseToken = onRequest(
  { secrets: [LICENSE_SECRET], cors: true, region: "us-central1" },
  async (req, res) => {
    if (req.method !== "POST") {
      res.status(405).json({ error: "method_not_allowed" });
      return;
    }

    const { deviceId, integrity, playIntegrityToken } = req.body || {};
    if (!deviceId || typeof deviceId !== "string") {
      res.status(400).json({ error: "deviceId_required" });
      return;
    }

    // 1. Local signature check, reported by SecurityManager.verifyOnStartup().
    //    This alone is weak (a modified client can just lie about it), which
    //    is exactly why Play Integrity below exists -- but it's a fast, free
    //    first filter.
    if (integrity === "UNSIGNED" || integrity === "SIGNED_UNKNOWN") {
      logger.warn("license: rejected bad signature", { deviceId, integrity });
      res.status(403).json({ error: "signature_rejected" });
      return;
    }

    // 2. Play Integrity verdict (the real check).
    let verdict = { ok: false, reason: "no_token" };
    if (playIntegrityToken) {
      try {
        const payload = await decodePlayIntegrityToken(playIntegrityToken);
        verdict = evaluateVerdict(payload);
      } catch (err) {
        logger.error("license: Play Integrity decode failed", { message: err.message });
        verdict = { ok: false, reason: "decode_error" };
      }
    }
    logger.info("license: integrity verdict", { deviceId, integrity, verdict });

    if (REQUIRE_PLAY_INTEGRITY && !verdict.ok) {
      res.status(403).json({ error: `integrity_rejected:${verdict.reason}` });
      return;
    }

    // 3. Issue the token.
    const { token, expiresAt } = signLicenseToken(deviceId, LICENSE_SECRET.value());
    res.status(200).json({ token, expiresAt });
  }
);

// ================================================================
// Leaderboard anti-cheat backend
//
// The client used to write straight to `leaderboards/{board}/scores/{uid}`
// in Firestore, which meant a tampered/rooted device could submit any
// score it wanted. Firestore rules now deny client writes to that path
// entirely (`allow write: if false;`) -- these two callable functions,
// using the Admin SDK, are the only way a score reaches the leaderboard,
// after validating the submission server-side.
// ================================================================

const LB_REGION = "asia-south1"; // same region as the Firestore database

// A submitted time below (par time * this fraction) is rejected as
// physically impossible. 0.4 leaves real headroom for skilled speedrunning
// while still catching anything that looks like an edited save.
const MIN_TIME_FRACTION_OF_PAR = 0.4;

const MAX_DEATHS = 999; // sanity cap, not a real gameplay limit
const MAX_LEVEL_ID = PAR_TIME_MS.length - 1;
const MAX_COINS = 5_000_000; // generous sanity cap, not a real economy limit

exports.submitLevelScore = onCall({ region: LB_REGION }, async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Must be signed in to submit a score.");
  }
  const uid = request.auth.uid;
  const { levelId, timeMs, deaths } = request.data || {};

  if (
    typeof levelId !== "number" || !Number.isInteger(levelId) ||
    levelId < 0 || levelId > MAX_LEVEL_ID
  ) {
    throw new HttpsError("invalid-argument", "levelId out of range.");
  }
  if (typeof timeMs !== "number" || !Number.isFinite(timeMs) || timeMs <= 0) {
    throw new HttpsError("invalid-argument", "timeMs must be a positive number.");
  }
  if (
    typeof deaths !== "number" || !Number.isInteger(deaths) ||
    deaths < 0 || deaths > MAX_DEATHS
  ) {
    throw new HttpsError("invalid-argument", "deaths out of range.");
  }

  const parMs = PAR_TIME_MS[levelId];
  const minPlausibleMs = parMs * MIN_TIME_FRACTION_OF_PAR;
  if (timeMs < minPlausibleMs) {
    throw new HttpsError(
      "invalid-argument",
      `timeMs ${timeMs} is below the plausible minimum (${minPlausibleMs}) for level ${levelId}.`
    );
  }

  const ref = db.collection("leaderboards").doc(`level_${levelId}`).collection("scores").doc(uid);
  const existing = await ref.get();
  const prevTime = existing.exists ? existing.data().bestTimeMs : null;
  const prevDeaths = existing.exists ? existing.data().bestDeaths : null;

  const bestTimeMs = prevTime == null ? timeMs : Math.min(prevTime, timeMs);
  const bestDeaths = prevDeaths == null ? deaths : Math.min(prevDeaths, deaths);

  const displayName = request.auth.token.name || "Noob";

  await ref.set({
    displayName,
    bestTimeMs,
    bestDeaths,
    updatedAt: Date.now(),
  });

  return { bestTimeMs, bestDeaths };
});

exports.submitGlobalScore = onCall({ region: LB_REGION }, async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Must be signed in to submit a score.");
  }
  const uid = request.auth.uid;
  const { furthestLevel, totalCoins } = request.data || {};

  if (
    typeof furthestLevel !== "number" || !Number.isInteger(furthestLevel) ||
    furthestLevel < 0 || furthestLevel > MAX_LEVEL_ID
  ) {
    throw new HttpsError("invalid-argument", "furthestLevel out of range.");
  }
  if (
    typeof totalCoins !== "number" || !Number.isInteger(totalCoins) ||
    totalCoins < 0 || totalCoins > MAX_COINS
  ) {
    throw new HttpsError("invalid-argument", "totalCoins out of range.");
  }

  const ref = db.collection("leaderboards").doc("global").collection("scores").doc(uid);
  const displayName = request.auth.token.name || "Noob";

  await ref.set({
    displayName,
    furthestLevel,
    totalCoins,
    updatedAt: Date.now(),
  });

  return { ok: true };
});

// ================================================================
// Friends / social graph backend
//
// All friend-relationship writes go through these functions using the
// Admin SDK, never directly from the client -- same anti-abuse pattern as
// the leaderboard functions above (see firestore.rules: users/{uid}/friends
// and users/{uid}/friendRequests are both allow write: if false for
// clients). This stops one player from silently writing themselves into
// someone else's friends list, forging a friend request's sender name, etc.
//
// Data model:
//   users/{uid}                        { displayName, friendCode }
//   friendCodes/{code}                 { uid }              -- code -> uid index
//   users/{uid}/friends/{friendUid}    { displayName, addedAt }
//   users/{uid}/friendRequests/{fromUid} { fromDisplayName, sentAt }
//
// Deploy just these:
//   firebase deploy --only functions:ensureFriendCode,functions:sendFriendRequest,functions:respondFriendRequest,functions:removeFriend,functions:getFriendsLeaderboard
// ================================================================

const FRIENDS_REGION = LB_REGION; // keep every social/leaderboard function in one region

const CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // no 0/O/1/I -- avoids lookalike mixups
const CODE_LENGTH = 8;
const MAX_FRIENDS = 200; // sanity ceiling, not a hard product decision

function randomFriendCode() {
  let code = "";
  for (let i = 0; i < CODE_LENGTH; i++) {
    code += CODE_ALPHABET[Math.floor(Math.random() * CODE_ALPHABET.length)];
  }
  return code;
}

function requireAuth(request) {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Must be signed in.");
  }
  return request.auth.uid;
}

/**
 * Returns the caller's existing friend code, generating and reserving a
 * unique one on first call. Idempotent -- safe to call every time the
 * Friends screen opens.
 */
exports.ensureFriendCode = onCall({ region: FRIENDS_REGION }, async (request) => {
  const uid = requireAuth(request);
  const displayName = request.auth.token.name || "Noob";
  const userRef = db.collection("users").doc(uid);

  const existing = await userRef.get();
  if (existing.exists && existing.data().friendCode) {
    // Keep displayName fresh in case it changed since the code was made.
    if (existing.data().displayName !== displayName) {
      await userRef.set({ displayName }, { merge: true });
    }
    return { code: existing.data().friendCode };
  }

  // Retry a handful of times on the astronomically unlikely collision.
  for (let attempt = 0; attempt < 8; attempt++) {
    const code = randomFriendCode();
    const codeRef = db.collection("friendCodes").doc(code);
    try {
      const reserved = await db.runTransaction(async (tx) => {
        const codeSnap = await tx.get(codeRef);
        if (codeSnap.exists) return false;
        tx.set(codeRef, { uid });
        tx.set(userRef, { displayName, friendCode: code }, { merge: true });
        return true;
      });
      if (reserved) return { code };
    } catch (err) {
      logger.error("ensureFriendCode transaction failed", { message: err.message });
    }
  }
  throw new HttpsError("resource-exhausted", "Could not allocate a friend code, try again.");
});

/**
 * Looks up a friend code and files a pending request on the target's
 * friendRequests subcollection. Does NOT create the friendship yet --
 * that only happens once the target accepts via respondFriendRequest.
 */
exports.sendFriendRequest = onCall({ region: FRIENDS_REGION }, async (request) => {
  const uid = requireAuth(request);
  const code = String(request.data?.code || "").trim().toUpperCase();
  if (code.length !== CODE_LENGTH) {
    throw new HttpsError("invalid-argument", "That code doesn't look right.");
  }

  const codeSnap = await db.collection("friendCodes").doc(code).get();
  if (!codeSnap.exists) {
    throw new HttpsError("not-found", "No player found with that code.");
  }
  const targetUid = codeSnap.data().uid;
  if (targetUid === uid) {
    throw new HttpsError("invalid-argument", "That's your own code.");
  }

  const alreadyFriends = await db.collection("users").doc(uid)
    .collection("friends").doc(targetUid).get();
  if (alreadyFriends.exists) {
    throw new HttpsError("already-exists", "You're already friends.");
  }

  const fromDisplayName = request.auth.token.name || "Noob";
  await db.collection("users").doc(targetUid)
    .collection("friendRequests").doc(uid)
    .set({ fromDisplayName, sentAt: Date.now() });

  return { ok: true };
});

/**
 * Accepts or declines an incoming request. Accepting writes BOTH sides of
 * the friendship in one transaction so the two players' friends lists can
 * never end up out of sync with each other.
 */
exports.respondFriendRequest = onCall({ region: FRIENDS_REGION }, async (request) => {
  const uid = requireAuth(request);
  const fromUid = String(request.data?.fromUid || "");
  const accept = Boolean(request.data?.accept);
  if (!fromUid) {
    throw new HttpsError("invalid-argument", "fromUid required.");
  }

  const requestRef = db.collection("users").doc(uid).collection("friendRequests").doc(fromUid);
  const reqSnap = await requestRef.get();
  if (!reqSnap.exists) {
    throw new HttpsError("not-found", "That request is no longer there.");
  }

  if (!accept) {
    await requestRef.delete();
    return { ok: true, accepted: false };
  }

  const myDisplayName = request.auth.token.name || "Noob";
  const theirDisplayName = reqSnap.data().fromDisplayName || "Noob";
  const myFriendsCount = (await db.collection("users").doc(uid).collection("friends").count().get()).data().count;
  if (myFriendsCount >= MAX_FRIENDS) {
    throw new HttpsError("resource-exhausted", "Friends list is full.");
  }

  await db.runTransaction(async (tx) => {
    tx.set(db.collection("users").doc(uid).collection("friends").doc(fromUid),
      { displayName: theirDisplayName, addedAt: Date.now() });
    tx.set(db.collection("users").doc(fromUid).collection("friends").doc(uid),
      { displayName: myDisplayName, addedAt: Date.now() });
    tx.delete(requestRef);
  });

  return { ok: true, accepted: true };
});

/** Removes a friendship from both sides. */
exports.removeFriend = onCall({ region: FRIENDS_REGION }, async (request) => {
  const uid = requireAuth(request);
  const friendUid = String(request.data?.friendUid || "");
  if (!friendUid) {
    throw new HttpsError("invalid-argument", "friendUid required.");
  }

  await db.runTransaction(async (tx) => {
    tx.delete(db.collection("users").doc(uid).collection("friends").doc(friendUid));
    tx.delete(db.collection("users").doc(friendUid).collection("friends").doc(uid));
  });

  return { ok: true };
});

/**
 * Returns the caller + all their friends' global standing (furthest level,
 * total coins), sorted like the global board. Friend counts are small
 * (capped at MAX_FRIENDS), so plain parallel doc reads are simpler and
 * plenty fast here -- no need for Firestore "in" query chunking.
 */
exports.getFriendsLeaderboard = onCall({ region: FRIENDS_REGION }, async (request) => {
  const uid = requireAuth(request);

  const friendsSnap = await db.collection("users").doc(uid).collection("friends").get();
  const uids = [uid, ...friendsSnap.docs.map((d) => d.id)];

  const scoreDocs = await Promise.all(
    uids.map((u) => db.collection("leaderboards").doc("global").collection("scores").doc(u).get())
  );

  const entries = scoreDocs.map((snap, i) => {
    const data = snap.exists ? snap.data() : {};
    return {
      uid: uids[i],
      displayName: data.displayName || (uids[i] === uid ? (request.auth.token.name || "Noob") : "Noob"),
      furthestLevel: data.furthestLevel || 0,
      totalCoins: data.totalCoins || 0,
    };
  });

  entries.sort((a, b) => b.furthestLevel - a.furthestLevel);
  return { entries };
});
