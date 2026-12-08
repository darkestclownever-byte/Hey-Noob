package com.ultrahacker.heynoob

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.appcompat.app.AppCompatActivity
import com.ultrahacker.heynoob.auth.FirebaseAuthManager
import com.ultrahacker.heynoob.databinding.ActivitySplashBinding
import com.ultrahacker.heynoob.ui.auth.LoginActivity
import com.ultrahacker.heynoob.ui.menu.MainMenuActivity

/**
 * Splash / startup Activity.
 *
 * Performs short visual flourish, lets the security module do its handshake,
 * then routes to MainMenuActivity. Kept lightweight: heavy work happens in
 * HeyNoobApp.onCreate.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Use splash layout then transition.
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Brand animation
        binding.splashLogo.alpha = 0f
        binding.splashLogo.scaleX = 0.85f
        binding.splashLogo.scaleY = 0.85f
        binding.splashLogo.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(450)
            .setInterpolator(AccelerateDecelerateInterpolator())
            .start()

        // One in-character taunt line per launch, fading in slightly after
        // the logo so it reads as a second beat. splashTip already exists in
        // the layout but was never populated with text before this.
        val taunts = resources.getStringArray(R.array.splash_taunts)
        binding.splashTip.text = taunts.random()
        binding.splashTip.animate()
            .alpha(1f)
            .setStartDelay(250)
            .setDuration(400)
            .start()

        // Quick route after a short delay: a remembered Firebase session goes
        // straight to the menu; otherwise the login/sign-up gate is shown. A
        // user who merely exited the game (never logged out) has a persisted
        // session, so they land back in the menu automatically.
        val signedIn = FirebaseAuthManager(this).isSignedIn
        val next = if (signedIn) MainMenuActivity::class.java else LoginActivity::class.java
        Handler(Looper.getMainLooper()).postDelayed({
            startActivity(Intent(this, next))
            overridePendingTransition(R.anim.fade_scale_in, android.R.anim.fade_out)
            finish()
        }, SPLASH_DURATION_MS)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        }
    }

    companion object {
        private const val SPLASH_DURATION_MS = 900L
    }
}