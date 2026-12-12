package com.ultrahacker.heynoob.ui.menu

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.databinding.FragmentLuckySpinBinding
import com.ultrahacker.heynoob.save.SaveSystem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Lucky Spin: one free weighted-random coin spin per calendar day. The
 * reward is decided by SaveSystem.spin() *before* the wheel animates --
 * the spin animation is purely cosmetic, landing on whatever was already
 * granted, never the other way around (no client-side reward manipulation
 * via animation timing).
 *
 * Shows a live countdown to the next spin once today's has been used, on
 * the same persistent-timestamp pattern as DailyRewardDialogFragment (see
 * SaveSystem.nextSpinAtMs()) -- correct across app restarts, activity
 * recreation, and logout/login, not just while this dialog stays open.
 */
class LuckySpinDialogFragment : DialogFragment() {

    private var _binding: FragmentLuckySpinBinding? = null
    private val binding get() = _binding!!
    private var spinning = false

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        setStyle(STYLE_NO_FRAME, R.style.Theme_HeyNoob)
        _binding = FragmentLuckySpinBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        isCancelable = true

        val saves = (requireActivity().application as HeyNoobApp).saves
        applyAvailability(saves, saves.canSpin())

        binding.btnSpin.setOnClickListener {
            if (spinning || !saves.canSpin()) return@setOnClickListener
            spinning = true
            // Disabled the instant the tap registers -- combined with
            // SaveSystem.canSpin() being timestamp-based (not an in-memory
            // flag), this is what stops rapid double-clicks, screen
            // close/reopen, or logout/login from granting a second spin;
            // canSpin() will say no regardless of what this dialog's own
            // in-memory `spinning` flag thinks.
            binding.btnSpin.isEnabled = false

            val reward = saves.spin() ?: run { spinning = false; return@setOnClickListener }
            val targetIndex = SaveSystem.SPIN_REWARDS.indexOf(reward).coerceAtLeast(0)

            binding.spinWheel.spinTo(targetIndex) {
                spinning = false
                (requireActivity().application as HeyNoobApp).audio.playSfx("reward_win")
                binding.spinResult.visibility = View.VISIBLE
                binding.spinResult.text = if (reward.cosmeticType != null) {
                    getString(R.string.lucky_spin_result_cosmetic_fmt, reward.label)
                } else {
                    getString(R.string.lucky_spin_result_coins_fmt, reward.coins)
                }
                binding.spinSubtitle.text = getString(R.string.lucky_spin_subtitle_used)
                startCountdownIfNeeded(saves)
            }
        }
        binding.btnSpinLater.setOnClickListener { dismiss() }
        binding.btnWatchAdSpin.setOnClickListener { watchAdForBonusSpin(saves) }

        startCountdownIfNeeded(saves)
    }

    /** Extra flat-amount coin bonus from a rewarded ad -- same
     * [com.ultrahacker.heynoob.ads.RewardedAdManager.AD_REWARD_COINS]
     * used by every other "Watch Ad" entry point (Shop, Daily Reward),
     * not a spin -- deliberately does NOT roll the SPIN_REWARDS table or
     * touch lastLuckySpinMs, so it can't interfere with the one free
     * daily spin and can't hand out a bigger reward than the other ad
     * buttons just because this screen happens to be a wheel. Can be
     * tapped repeatedly, once per ad watched -- no daily cap on the
     * SaveSystem side, only the friction of watching a full ad each time. */
    private fun watchAdForBonusSpin(saves: SaveSystem) {
        if (spinning) return
        val app = requireActivity().application as HeyNoobApp
        val bonusCoins = com.ultrahacker.heynoob.ads.RewardedAdManager.AD_REWARD_COINS
        binding.btnWatchAdSpin.isEnabled = false
        app.rewardedAds.showAd(
            activity = requireActivity(),
            onReward = {
                saves.addCoins(bonusCoins)
                app.audio.playSfx("reward_win")
                _binding?.let { currentBinding ->
                    currentBinding.btnWatchAdSpin.isEnabled = true
                    currentBinding.spinResult.visibility = View.VISIBLE
                    currentBinding.spinResult.text =
                        getString(R.string.lucky_spin_result_coins_fmt, bonusCoins)
                }
            },
            onUnavailable = {
                _binding?.btnWatchAdSpin?.isEnabled = true
                context?.let { context ->
                    android.widget.Toast.makeText(
                        context, R.string.watch_ad_not_ready, android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDismissed = { _binding?.btnWatchAdSpin?.isEnabled = true }
        )
    }

    private fun applyAvailability(saves: SaveSystem, canSpin: Boolean) {
        binding.spinSubtitle.text = getString(
            if (canSpin) R.string.lucky_spin_subtitle_ready else R.string.lucky_spin_subtitle_used
        )
        binding.btnSpin.isEnabled = canSpin
        binding.spinCountdown.isVisible = !canSpin
        // Once today's free spin is gone (right after using it, or on
        // reopening the dialog later the same day), offer the ad-funded
        // bonus spin as an alternative to just waiting for the countdown.
        binding.btnWatchAdSpin.isVisible = !canSpin
    }

    private fun startCountdownIfNeeded(saves: SaveSystem) {
        val nextAt = saves.nextSpinAtMs() ?: return
        binding.spinCountdown.isVisible = true
        binding.btnWatchAdSpin.isVisible = true
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    val remaining = nextAt - System.currentTimeMillis()
                    if (remaining <= 0) {
                        applyAvailability(saves, true)
                        break
                    }
                    binding.spinCountdown.text =
                        getString(R.string.lucky_spin_countdown_fmt, formatDuration(remaining))
                    delay(1000)
                }
            }
        }
    }

    private fun formatDuration(ms: Long): String {
        val totalSeconds = ms / 1000
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return "%02d:%02d:%02d".format(h, m, s)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "lucky_spin"
    }
}
