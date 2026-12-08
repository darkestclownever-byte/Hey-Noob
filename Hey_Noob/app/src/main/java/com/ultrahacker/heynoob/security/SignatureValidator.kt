package com.ultrahacker.heynoob.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * Convenience helpers for signature pinning + APK body hashing.
 */
object SignatureValidator {

    fun signaturesOf(context: Context): List<ByteArray> {
        return try {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val si = info.signingInfo ?: return emptyList()
                (if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory)
                    .map { it.toByteArray() }
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                info.signatures?.map { it.toByteArray() }.orEmpty()
            }
        } catch (t: Throwable) {
            emptyList()
        }
    }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /** True if any installed signature matches the expected SHA-256 hex. */
    fun isSignedWith(context: Context, expectedSha256Hex: String): Boolean {
        val expected = expectedSha256Hex.lowercase()
        return signaturesOf(context).any { sha256(it) == expected }
    }
}