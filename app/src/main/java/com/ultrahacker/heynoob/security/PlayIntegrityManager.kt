package com.ultrahacker.heynoob.security

import android.content.Context
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.IntegrityTokenRequest
import com.ultrahacker.heynoob.logging.AppLogger
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Wraps Google Play's Integrity API (Standard API).
 *
 * This class only *requests* an integrity token from Play on-device -- it
 * does NOT decide whether the device/app/account are legitimate. That
 * decision requires decrypting and verifying the token server-side with the
 * Google Play Integrity decryption keys (see docs/SECURITY.md); the raw
 * token itself is opaque and meaningless to the client.
 *
 * Flow:
 *  1. Client calls [requestIntegrityToken] with a per-request nonce.
 *  2. The opaque token is sent to our backend alongside the existing
 *     license request (see [com.ultrahacker.heynoob.network.LicenseClient]).
 *  3. The backend calls Google's Play Integrity decryption endpoint,
 *     inspects the deviceRecognitionVerdict / appIntegrity / accountDetails
 *     verdicts, and only then issues (or denies) a license token.
 *
 * This never blocks app startup: if the Play Integrity call fails (no
 * Play Services, offline, quota, emulator without Play Store, etc.) we
 * return null and fall back to the existing signature-hash check alone --
 * the backend can decide how strict to be when no integrity token is
 * present.
 */
class PlayIntegrityManager(private val context: Context) {

    /**
     * Requests a Standard Integrity token tied to [requestHash] -- normally
     * a hash of the license request payload (deviceId + nonce), so the
     * token can't be replayed against a different request.
     *
     * Returns null on any failure; callers should treat that the same as
     * "no integrity signal available" rather than crash or block the user.
     */
    suspend fun requestIntegrityToken(requestHash: String): String? {
        return try {
            val integrityManager = IntegrityManagerFactory.create(context)
            val request = IntegrityTokenRequest.builder()
                .setCloudProjectNumber(CLOUD_PROJECT_NUMBER)
                .setNonce(requestHash)
                .build()

            suspendCancellableCoroutine { cont ->
                integrityManager.requestIntegrityToken(request)
                    .addOnSuccessListener { response ->
                        AppLogger.i("Play Integrity token obtained")
                        if (cont.isActive) cont.resume(response.token())
                    }
                    .addOnFailureListener { e ->
                        AppLogger.w("Play Integrity token request failed: ${e.message}")
                        if (cont.isActive) cont.resume(null)
                    }
            }
        } catch (t: Throwable) {
            AppLogger.w("Play Integrity unavailable: ${t.message}")
            null
        }
    }

    companion object {
        // Project number for "hey--noob" -- same number that prefixes this
        // project's Google Sign-In web client ID in FirebaseAuthManager.kt.
        private const val CLOUD_PROJECT_NUMBER = 415003410558L
    }
}
