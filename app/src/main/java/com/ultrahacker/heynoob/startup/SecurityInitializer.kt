package com.ultrahacker.heynoob.startup

import android.content.Context
import androidx.startup.Initializer
import com.ultrahacker.heynoob.security.SignatureValidator

/**
 * App Startup initializer that runs a fast, non-blocking signature sanity check
 * before the first Activity. The authoritative integrity/license decision is
 * still made by [com.ultrahacker.heynoob.security.SecurityManager] +the backend;
 * this is an early tripwire.
 */
class SecurityInitializer : Initializer<SecurityInitializer.Result> {

    data class Result(val signatureCount: Int)

    override fun create(context: Context): Result {
        val sigs = SignatureValidator.signaturesOf(context)
        // Do not hard-fail here (Play App Signing re-signs); real enforcement is
        // in SecurityManager.verifyOnStartup() + backend license check.
        return Result(sigs.size)
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}