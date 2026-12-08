package com.ultrahacker.heynoob.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import com.ultrahacker.heynoob.network.LicenseClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/**
 * Security + integrity manager.
 *
 * Performs three things:
 *  1. Verifies the install was signed by the expected key.
 *  2. Computes a SHA-256 of the APK body (cache for telemetry).
 *  3. Talks to the backend to obtain a license token before allowing remote
 *     content downloads.
 *
 * Design: the only state trusted for security decisions is on the backend.
 * The client treats its own data as adversarial — we never trust shared prefs,
 * client-side checksums, or installed package flags alone.
 */
class SecurityManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val playIntegrity = PlayIntegrityManager(context)
    @Volatile private var licenseToken: String? = null

    enum class IntegrityLevel { UNSIGNED, SIGNED_UNKNOWN, SIGNED_DEBUG, SIGNED_PRODUCTION }

    /**
     * Synchronous integrity check used at startup.
     */
    fun verifyOnStartup(): IntegrityLevel {
        return try {
            val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = context.packageManager.getPackageInfo(
                    context.packageName, PackageManager.GET_SIGNING_CERTIFICATES
                )
                info.signingInfo?.let {
                    if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory
                }
            } else {
                @Suppress("DEPRECATION")
                val info = context.packageManager.getPackageInfo(
                    context.packageName, PackageManager.GET_SIGNATURES
                )
                info.signatures
            }
            val hash = sigs?.firstOrNull()?.toByteArray()?.let(::sha256) ?: return IntegrityLevel.UNSIGNED
            when {
                hash.contentEquals(EXPECTED_PROD_SHA256)    -> IntegrityLevel.SIGNED_PRODUCTION
                hash.contentEquals(EXPECTED_DEBUG_SHA256)   -> IntegrityLevel.SIGNED_DEBUG
                else                                         -> IntegrityLevel.SIGNED_UNKNOWN
            }
        } catch (t: Throwable) {
            IntegrityLevel.UNSIGNED
        }
    }

    /**
     * Async: fetch a license token from the backend. Returns null if denied.
     */
    suspend fun fetchLicenseToken(): String? = withContext(Dispatchers.IO) {
        licenseToken?.let { return@withContext it }
        val deviceId = deviceFingerprint()
        // requestHash binds the integrity token to this exact request so it
        // can't be captured and replayed against a different deviceId later.
        val integrityToken = playIntegrity.requestIntegrityToken(requestHash = deviceId)
        val token = LicenseClient.obtainLicenseToken(
            deviceId,
            integrityLevel = verifyOnStartup().name,
            playIntegrityToken = integrityToken
        )
        if (token != null) licenseToken = token
        token
    }

    fun cachedLicenseToken(): String? = licenseToken

    fun licenseTokenOrNull(): String? = licenseToken

    fun deviceFingerprint(): String {
        val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        return sha256Hex((androidId ?: "0") + Build.MODEL + Build.BRAND)
    }

    fun verifyApkSha256(expected: String): Boolean {
        val path = context.packageCodePath
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            context.contentResolver.openInputStream(android.net.Uri.fromFile(java.io.File(path)))?.use { input ->
                val buf = ByteArray(8192)
                var read: Int
                while (input.read(buf).also { read = it } > 0) md.update(buf, 0, read)
            } ?: return false
            val hex = md.digest().joinToString("") { "%02x".format(it) }
            hex.equals(expected, ignoreCase = true)
        } catch (t: Throwable) {
            false
        }
    }

    private fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    private fun sha256Hex(s: String): String =
        sha256(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    companion object {
        // Generated at build time from your upload keystore:
        //   keytool -list -v -keystore release.keystore | openssl sha256 -binary | base64
        // For the example here we leave them as 32-byte sentinels; replace
        // before shipping.
        private val EXPECTED_PROD_SHA256 = ByteArray(32)
        private val EXPECTED_DEBUG_SHA256 = ByteArray(32)
    }
}