package com.ultrahacker.heynoob.ui.auth

import android.content.Intent
import android.os.Bundle
import android.util.Patterns
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.ultrahacker.heynoob.auth.FirebaseAuthManager
import com.ultrahacker.heynoob.databinding.ActivityLoginBinding
import com.ultrahacker.heynoob.ui.menu.MainMenuActivity
import kotlinx.coroutines.launch

/**
 * Login / Sign-up gate.
 *
 * Shown when no Firebase user is signed in (first launch, or after logout). A
 * signed-in session is remembered by Firebase across app restarts, so a user
 * who only exits the game — without logging out — skips this screen entirely
 * (see [com.ultrahacker.heynoob.MainActivity]).
 *
 * One screen, two modes (Login / Sign-up) toggled in place, plus Google sign-in.
 */
class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private val authManager by lazy { FirebaseAuthManager(this) }

    private var signUpMode = false

    private val googleLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            val idToken = account?.idToken
            if (idToken == null) {
                showError("Google sign-in did not return a token.")
                setLoading(false)
                return@registerForActivityResult
            }
            lifecycleScope.launch {
                authManager.signInWithGoogle(idToken)
                    .onSuccess { goToMenu() }
                    .onFailure { showError(it.message ?: "Google sign-in failed."); setLoading(false) }
            }
        } catch (e: ApiException) {
            showError("Google sign-in failed (${e.statusCode}).")
            setLoading(false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Already signed in? Skip straight to the menu.
        if (authManager.isSignedIn) { goToMenu(); return }

        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnPrimary.setOnClickListener { onPrimaryAction() }
        binding.btnToggleMode.setOnClickListener { toggleMode() }
        binding.btnForgot.setOnClickListener { onForgotPassword() }
        binding.btnGoogle.setOnClickListener { onGoogleSignIn() }

        applyMode()
    }

    private fun toggleMode() {
        signUpMode = !signUpMode
        clearError()
        applyMode()
    }

    private fun applyMode() {
        binding.nameLayout.isVisible = signUpMode
        if (signUpMode) {
            binding.authHeading.text = getString(com.ultrahacker.heynoob.R.string.auth_signup_heading)
            binding.btnPrimary.text = getString(com.ultrahacker.heynoob.R.string.auth_signup)
            binding.btnToggleMode.text = getString(com.ultrahacker.heynoob.R.string.auth_switch_to_login)
            binding.btnForgot.isVisible = false
        } else {
            binding.authHeading.text = getString(com.ultrahacker.heynoob.R.string.auth_login_heading)
            binding.btnPrimary.text = getString(com.ultrahacker.heynoob.R.string.auth_login)
            binding.btnToggleMode.text = getString(com.ultrahacker.heynoob.R.string.auth_switch_to_signup)
            binding.btnForgot.isVisible = true
        }
    }

    private fun onPrimaryAction() {
        clearError()
        val email = binding.emailInput.text?.toString()?.trim().orEmpty()
        val password = binding.passwordInput.text?.toString().orEmpty()
        val name = binding.nameInput.text?.toString()?.trim().orEmpty()

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showError("Enter a valid email."); return
        }
        if (password.length < 6) {
            showError("Password must be at least 6 characters."); return
        }
        if (signUpMode && name.isBlank()) {
            showError("Enter a display name."); return
        }

        setLoading(true)
        lifecycleScope.launch {
            val result = if (signUpMode)
                authManager.signUpWithEmail(email, password, name)
            else
                authManager.signInWithEmail(email, password)

            result
                .onSuccess {
                    if (signUpMode) {
                        // Fire-and-forget: a failed verification email shouldn't
                        // block the new user from reaching the menu. They can
                        // always resend it later from the Profile screen.
                        authManager.sendEmailVerification()
                        showVerifyEmailPrompt(email)
                    } else {
                        goToMenu()
                    }
                }
                .onFailure {
                    showError(friendlyError(it))
                    setLoading(false)
                }
        }
    }

    /** Shown once, right after sign-up, so new users know a verification
     *  link is on its way and where to resend it if it doesn't arrive. */
    private fun showVerifyEmailPrompt(email: String) {
        android.app.AlertDialog.Builder(this)
            .setTitle("Verify your email")
            .setMessage(
                "We sent a verification link to $email.\n\n" +
                "You can play right away — verifying just secures your " +
                "account and cloud save. Resend anytime from your Profile."
            )
            .setCancelable(false)
            .setPositiveButton(android.R.string.ok) { _, _ -> goToMenu() }
            .show()
    }

    private fun onForgotPassword() {
        val email = binding.emailInput.text?.toString()?.trim().orEmpty()
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showError("Enter your email above first, then tap Forgot."); return
        }
        setLoading(true)
        lifecycleScope.launch {
            authManager.sendPasswordReset(email)
                .onSuccess {
                    android.app.AlertDialog.Builder(this@LoginActivity)
                        .setTitle("Check your email")
                        .setMessage(
                            "If $email has a password account, a reset link is on " +
                            "its way.\n\nIt can take a minute and may land in Spam/" +
                            "Promotions (from noreply@hey--noob.firebaseapp.com).\n\n" +
                            "Note: accounts created with Google don't have a password."
                        )
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                }
                .onFailure { showError(friendlyError(it)) }
            setLoading(false)
        }
    }

    private fun onGoogleSignIn() {
        if (!authManager.isGoogleConfigured) {
            showError("Google sign-in isn't configured yet. Use email/password.")
            return
        }
        clearError()
        setLoading(true)
        val client = authManager.googleSignInClient(this)
        googleLauncher.launch(client.signInIntent)
    }

    private fun friendlyError(t: Throwable): String {
        val msg = t.message ?: return "Something went wrong."
        return when {
            msg.contains("password is invalid", true) ||
                msg.contains("INVALID_LOGIN", true) -> "Wrong email or password."
            msg.contains("no user record", true) -> "No account for this email. Sign up first."
            msg.contains("already in use", true) -> "This email already has an account. Log in."
            msg.contains("network", true) -> "Network error. Check your connection."
            else -> msg
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.progress.isVisible = loading
        binding.btnPrimary.isEnabled = !loading
        binding.btnGoogle.isEnabled = !loading
        binding.btnToggleMode.isEnabled = !loading
    }

    private fun showError(message: String) {
        binding.errorText.text = message
        binding.errorText.visibility = View.VISIBLE
    }

    private fun clearError() {
        binding.errorText.visibility = View.GONE
    }

    private fun goToMenu() {
        startActivity(Intent(this, MainMenuActivity::class.java))
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }
}
