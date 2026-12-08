package com.ultrahacker.heynoob.auth

import android.app.Activity
import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.ultrahacker.heynoob.logging.AppLogger
import kotlinx.coroutines.tasks.await

class FirebaseAuthManager(private val context: Context) {
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()

    val currentUser get() = auth.currentUser
    val isSignedIn get() = currentUser != null

    suspend fun signInWithGoogle(idToken: String): Result<AuthResult> = runCatching {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        auth.signInWithCredential(credential).await()
    }.onFailure { AppLogger.e("Firebase Google sign-in failed", it) }

    /** Email/password sign-in for an existing account. */
    suspend fun signInWithEmail(email: String, password: String): Result<AuthResult> = runCatching {
        auth.signInWithEmailAndPassword(email.trim(), password).await()
    }.onFailure { AppLogger.e("Firebase email sign-in failed", it) }

    /** Create a new account with email/password, then set an optional display name. */
    suspend fun signUpWithEmail(
        email: String,
        password: String,
        displayName: String? = null
    ): Result<AuthResult> = runCatching {
        val result = auth.createUserWithEmailAndPassword(email.trim(), password).await()
        if (!displayName.isNullOrBlank()) {
            val req = com.google.firebase.auth.UserProfileChangeRequest.Builder()
                .setDisplayName(displayName.trim())
                .build()
            result.user?.updateProfile(req)?.await()
        }
        result
    }.onFailure { AppLogger.e("Firebase email sign-up failed", it) }

    /** Send a password-reset email. */
    suspend fun sendPasswordReset(email: String): Result<Unit> = runCatching {
        auth.sendPasswordResetEmail(email.trim()).await()
        Unit
    }.onFailure { AppLogger.e("Firebase password reset failed", it) }

    suspend fun signOut(): Result<Unit> = runCatching {
        auth.signOut()
    }.onFailure { AppLogger.e("Firebase sign-out failed", it) }

    /** True if the currently signed-in user has verified their email
     *  (always true for Google sign-in, since Google already verified it). */
    val isEmailVerified: Boolean get() = currentUser?.let { it.isEmailVerified || it.providerData.any { p -> p.providerId == "google.com" } } ?: false

    /** Send a verification email to the currently signed-in user. No-op / failure
     *  if there's no signed-in user or they're already verified. */
    suspend fun sendEmailVerification(): Result<Unit> = runCatching {
        val user = currentUser ?: throw IllegalStateException("No signed-in user.")
        user.sendEmailVerification().await()
        Unit
    }.onFailure { AppLogger.e("Sending email verification failed", it) }

    /** Refreshes the cached FirebaseUser from the server so [isEmailVerified]
     *  reflects a verification that just happened (e.g. user tapped the link
     *  in another tab, then returned to the app). */
    suspend fun reloadUser(): Result<Unit> = runCatching {
        currentUser?.reload()?.await()
        Unit
    }.onFailure { AppLogger.e("Reloading user failed", it) }

    fun googleSignInClient(activity: Activity): GoogleSignInClient {
        // NOTE: replace WEB_CLIENT_ID with the OAuth 2.0 "Web client" id from the
        // Firebase console (Authentication -> Sign-in method -> Google). Until a
        // real id + matching google-services.json (with a non-empty oauth_client)
        // are in place, Google sign-in will fail gracefully; email/password works.
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(WEB_CLIENT_ID)
            .requestEmail()
            .build()
        return GoogleSignIn.getClient(activity, gso)
    }

    /** True once a real web client id has been configured. */
    val isGoogleConfigured: Boolean get() = WEB_CLIENT_ID != WEB_CLIENT_ID_PLACEHOLDER

    companion object {
        private const val WEB_CLIENT_ID_PLACEHOLDER = "YOUR_WEB_CLIENT_ID"
        // Firebase "Web client" id (oauth_client with client_type 3 in
        // google-services.json). Used to request the ID token for Google sign-in.
        private const val WEB_CLIENT_ID =
            "415003410558-8m6d2le3duq05ec4k9oilkpidp5516pl.apps.googleusercontent.com"
    }
}
