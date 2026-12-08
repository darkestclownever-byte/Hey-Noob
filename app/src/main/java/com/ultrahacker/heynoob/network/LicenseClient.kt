package com.ultrahacker.heynoob.network

import com.google.gson.Gson
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Talks to the licensing endpoint. The backend is the source of truth; this
 * client only caches the resulting token and re-uses it until expiry.
 *
 * The endpoint signs tokens with a per-build secret; the client never sees
 * that secret. The server is also responsible for rate-limiting per device.
 */
object LicenseClient {

    private val client = OkHttpClient()
    private val gson = Gson()

    data class LicenseRequest(
        val deviceId: String,
        val integrity: String,
        val build: String,
        // Opaque Play Integrity Standard API token, or null if it couldn't
        // be obtained (no Play Services, offline, quota, etc). The backend
        // decrypts/verifies this against Google's servers -- the client
        // never interprets it itself. A null value means "no additional
        // signal available", not "verified" or "denied"; it's up to the
        // backend policy how strict to be in that case.
        val playIntegrityToken: String? = null
    )

    data class LicenseResponse(
        val token: String,
        val expiresAt: Long
    )

    // Deployed Firebase Cloud Function (functions/index.js -> exports.licenseToken).
    // The default v2 HTTPS Function URL shape is:
    //   https://<region>-<project-id>.cloudfunctions.net/<functionName>
    // For this project that's:
    private const val LICENSE_URL = "https://us-central1-hey--noob.cloudfunctions.net/licenseToken"

    fun obtainLicenseToken(
        deviceId: String,
        integrityLevel: String,
        playIntegrityToken: String? = null
    ): String? {
        return try {
            val body = gson.toJson(
                LicenseRequest(deviceId, integrityLevel, "1.0.0", playIntegrityToken)
            ).toRequestBody("application/json".toMediaType())
            val req = Request.Builder().url(LICENSE_URL).post(body).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val text = resp.body?.string() ?: return null
                gson.fromJson(text, LicenseResponse::class.java).token
            }
        } catch (t: Throwable) {
            null
        }
    }
}