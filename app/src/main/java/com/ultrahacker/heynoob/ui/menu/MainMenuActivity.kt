package com.ultrahacker.heynoob.ui.menu

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ironsource.mediationsdk.IronSource
import com.ultrahacker.heynoob.GameActivity
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.databinding.ActivityMainMenuBinding
import com.ultrahacker.heynoob.ui.achievements.AchievementsActivity
import com.ultrahacker.heynoob.ui.shop.ShopActivity
import com.ultrahacker.heynoob.ui.levels.LevelSelectActivity
import com.ultrahacker.heynoob.ui.auth.ProfileActivity
import com.ultrahacker.heynoob.ui.settings.SettingsActivity
import com.ultrahacker.heynoob.ui.stats.StatsActivity
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.ui.common.addPressFeedback
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Main menu. Entry hub after the splash. Continues from the furthest level or
 * routes to level selection, downloads, settings, etc.
 */
class MainMenuActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainMenuBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainMenuBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val app = application as HeyNoobApp

        if (app.remoteConfig.isMaintenanceMode()) {
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Maintenance")
                .setMessage(app.remoteConfig.maintenanceMessage())
                .setCancelable(false)
                .setPositiveButton(android.R.string.ok) { _, _ -> finishAffinity() }
                .show()
            return
        }

        // Debug-only convenience: unlocks everything so testing doesn't
        // require manually grinding coins/levels. Gated on BuildConfig.DEBUG
        // so it's automatically OFF in release builds -- no more relying on
        // remembering to delete a line before shipping.
        if (com.ultrahacker.heynoob.BuildConfig.DEBUG) {
            app.saves.debugUnlockEverything()
        }

        // NOTE: intentionally not reading app.saves.progress.value here.
        // HeyNoobApp loads the signed-in account's real progress
        // asynchronously (bindUser() pulls + merges the Firestore cloud
        // doc), and the splash screen ahead of this Activity only waits a
        // fixed delay, not for that load to finish. A one-time snapshot
        // taken here could be the pre-load default (furthestLevel/
        // currentLevel = 0) baked into the Continue/Play click listeners
        // below, sending the player back to Level 1 even after the real
        // progress finishes loading a moment later. Reading
        // app.saves.progress.value fresh at click time (and updating
        // btnContinue's visibility from the live collector further down)
        // avoids that stale-snapshot bug.

        // Live-updating instead of a one-time read: a DialogFragment shown
        // ON TOP of this Activity (Daily Reward, Lucky Spin) never triggers
        // MainMenuActivity's onResume, since the Activity underneath is
        // never actually paused for a same-Activity dialog overlay. Reading
        // .value once here would then only refresh on a real onCreate
        // (e.g. app restart) -- exactly the "coins update everywhere except
        // Main Menu until I restart the app" symptom. Collecting the flow
        // keeps this in sync with every other screen without depending on
        // Activity lifecycle callbacks that don't fire for this case.
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                app.saves.progress.collect { p ->
                    binding.coinBalanceText.text = "%,d".format(p.coins)
                    binding.dailyRewardBadge.isVisible = app.saves.canClaimDailyReward()
                    binding.btnContinue.isVisible = p.furthestLevel > 0
                }
            }
        }

        binding.btnContinue.setOnClickListener {
            val p = app.saves.progress.value
            launchGame(p.currentLevel.coerceAtLeast(0))
        }
        binding.btnPlay.setOnClickListener {
            launchGame(app.saves.progress.value.furthestLevel)
        }
        binding.btnLevels.setOnClickListener {
            startActivity(Intent(this, LevelSelectActivity::class.java))
            overridePendingTransition(R.anim.fade_scale_in, android.R.anim.fade_out)
        }
        binding.btnShop.setOnClickListener {
            startActivity(Intent(this, ShopActivity::class.java))
            overridePendingTransition(R.anim.fade_scale_in, android.R.anim.fade_out)
        }
        binding.btnDailyReward.setOnClickListener {
            DailyRewardDialogFragment().show(supportFragmentManager, DailyRewardDialogFragment.TAG)
        }
        binding.btnLuckySpin.isVisible = app.remoteConfig.isLuckySpinEnabled()
        binding.luckySpinBadge.isVisible = app.remoteConfig.isLuckySpinEnabled()
        binding.btnLuckySpin.setOnClickListener {
            LuckySpinDialogFragment().show(supportFragmentManager, LuckySpinDialogFragment.TAG)
        }
        binding.btnAchievements.setOnClickListener {
            startActivity(Intent(this, AchievementsActivity::class.java))
            overridePendingTransition(R.anim.fade_scale_in, android.R.anim.fade_out)
        }
        binding.btnLeaderboards.setOnClickListener {
            startActivity(Intent(this, com.ultrahacker.heynoob.ui.leaderboard.LeaderboardActivity::class.java))
            overridePendingTransition(R.anim.fade_scale_in, android.R.anim.fade_out)
        }
        binding.btnChallenges.setOnClickListener {
            startActivity(Intent(this, com.ultrahacker.heynoob.ui.challenges.ChallengesActivity::class.java))
            overridePendingTransition(R.anim.fade_scale_in, android.R.anim.fade_out)
        }
        binding.btnEvents.setOnClickListener {
            startActivity(Intent(this, com.ultrahacker.heynoob.ui.events.EventsActivity::class.java))
            overridePendingTransition(R.anim.fade_scale_in, android.R.anim.fade_out)
        }
        binding.btnStats.setOnClickListener {
            startActivity(Intent(this, StatsActivity::class.java))
            overridePendingTransition(R.anim.fade_scale_in, android.R.anim.fade_out)
        }
        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
            overridePendingTransition(R.anim.fade_scale_in, android.R.anim.fade_out)
        }
        binding.btnProfile.setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
            overridePendingTransition(R.anim.fade_scale_in, android.R.anim.fade_out)
        }
        // Top-left avatar icon: same destination as the Profile row below,
        // just a second entry point -- it had no click listener at all
        // before, so tapping it silently did nothing.
        val openProfile = View.OnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
            overridePendingTransition(R.anim.fade_scale_in, android.R.anim.fade_out)
        }
        binding.avatarCircle.setOnClickListener(openProfile)
        binding.avatarIcon.setOnClickListener(openProfile)

        // Same subtle press-down "give" on every primary menu button --
        // doesn't touch the click listeners above, just layers a tiny scale
        // animation on top of them.
        for (button in listOf(
            binding.btnContinue, binding.btnPlay, binding.btnLevels, binding.btnShop,
            binding.btnDailyReward, binding.btnLuckySpin, binding.btnAchievements,
            binding.btnLeaderboards, binding.btnChallenges, binding.btnEvents, binding.btnStats, binding.btnSettings, binding.btnProfile
        )) {
            button.addPressFeedback()
        }

        // Previously checked canClaimDailyReward() synchronously right here,
        // which could run before HeyNoobApp's async bindUser() (a Firestore
        // pull) has finished -- if it hadn't, this read the pre-load
        // default progress (lastDailyRewardClaimMs = 0) and showed the
        // dialog even when today's reward was already claimed, every time
        // the app was reopened. Waiting for saves.ready first means this
        // only ever runs against the real, fully-loaded account progress.
        lifecycleScope.launch {
            app.saves.ready.first { it }
            if (app.saves.canClaimDailyReward() &&
                supportFragmentManager.findFragmentByTag(DailyRewardDialogFragment.TAG) == null
            ) {
                DailyRewardDialogFragment().show(supportFragmentManager, DailyRewardDialogFragment.TAG)
            }
        }

        // Cosmetic-only: surface pending friend requests right on the home
        // screen so players don't have to open Leaderboards to notice one.
        // Doesn't touch any existing click behavior.
        lifecycleScope.launch {
            binding.leaderboardBadge.isVisible = app.friends.fetchPendingRequests().isNotEmpty()
        }
    }

    private fun launchGame(levelId: Int) {
        startActivity(Intent(this, GameActivity::class.java).apply {
            putExtra(GameActivity.EXTRA_LEVEL_ID, levelId)
        })
        overridePendingTransition(R.anim.fade_scale_in, android.R.anim.fade_out)
    }

    override fun onStart() {
        super.onStart()
        val app = application as HeyNoobApp
        lifecycleScope.launch {
            app.adsInitialized.first { it }
            app.saves.ready.first { it }
            if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) &&
                !app.saves.isAdsRemoved()
            ) {
                app.bannerAds.loadBanner(this@MainMenuActivity, binding.bannerContainer)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        IronSource.onResume(this)
    }

    override fun onPause() {
        super.onPause()
        IronSource.onPause(this)
    }

    override fun onStop() {
        (application as HeyNoobApp).bannerAds.destroyBanner()
        super.onStop()
    }
}