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
import com.ultrahacker.heynoob.ads.RewardClaimDialog
import com.ultrahacker.heynoob.databinding.FragmentLuckySpinBinding
import com.ultrahacker.heynoob.save.SaveSystem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Lucky Spin: one free weighted-random spin per calendar day, plus an
 * ad-earned bonus spin that is queued until the player opens this screen.
 * The wheel reveals the selected result; ad-earned prizes remain pending
 * until the player explicitly taps Claim.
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
        binding.btnSpin.setOnClickListener {
            if (spinning || !saves.canSpin()) return@setOnClickListener
            spinWheel(saves, bonusAdSpin = false)
        }
        binding.btnSpinLater.setOnClickListener { dismiss() }
        binding.btnWatchAdSpin.setOnClickListener { watchAdForBonusSpin(saves) }

        // A completed ad only records an entitlement. Roll/grant the bonus
        // when the player opens this screen, never from the ad callback.
        if (saves.hasPendingAdSpin()) {
            binding.btnSpin.isEnabled = false
            binding.btnWatchAdSpin.isVisible = false
            spinWheel(saves, bonusAdSpin = true)
        } else {
            applyAvailability(saves, saves.canSpin())
            startCountdownIfNeeded(saves)
        }
    }

    private fun spinWheel(saves: SaveSystem, bonusAdSpin: Boolean) {
        if (spinning) return
        spinning = true
        binding.btnSpin.isEnabled = false
        binding.btnWatchAdSpin.isEnabled = false

        val reward = if (bonusAdSpin) {
            saves.preparePendingAdSpin() ?: run {
                spinning = false
                applyAvailability(saves, saves.canSpin())
                return
            }
        } else {
            saves.spin() ?: run {
                spinning = false
                applyAvailability(saves, saves.canSpin())
                return
            }
        }
        val targetIndex = SaveSystem.SPIN_REWARDS.indexOfFirst {
            it.cosmeticType == reward.cosmeticType && it.weight == reward.weight && it.coins == reward.coins
        }.coerceAtLeast(0)
        val rewardLabel = if (reward.cosmeticType != null) {
            getString(R.string.lucky_spin_result_cosmetic_fmt, reward.label)
        } else {
            getString(R.string.lucky_spin_result_coins_fmt, reward.coins)
        }
        val claimLabel = if (reward.cosmeticType != null) {
            reward.label
        } else {
            getString(R.string.reward_claim_coins_fmt, reward.coins)
        }

        binding.spinWheel.spinTo(targetIndex) {
            spinning = false
            binding.spinResult.visibility = View.VISIBLE
            binding.spinResult.text = rewardLabel

            if (bonusAdSpin) {
                RewardClaimDialog.show(
                    requireActivity(),
                    getString(R.string.reward_claim_prompt_fmt, claimLabel)
                ) {
                    if (saves.claimPendingAdSpinReward() != null) {
                        (requireActivity().application as HeyNoobApp).audio.playSfx("reward_win")
                    }
                    applyAvailability(saves, saves.canSpin())
                    startCountdownIfNeeded(saves)
                }
            } else {
                (requireActivity().application as HeyNoobApp).audio.playSfx("reward_win")
                applyAvailability(saves, saves.canSpin())
                startCountdownIfNeeded(saves)
            }
        }
    }

    /** A completed ad queues one bonus spin. Its reward is not chosen or
     * displayed until the player opens the Lucky Spin screen again. */
    private fun watchAdForBonusSpin(saves: SaveSystem) {
        if (spinning) return
        val app = requireActivity().application as HeyNoobApp
        binding.btnWatchAdSpin.isEnabled = false
        app.rewardedAds.showAd(
            activity = requireActivity(),
            onReward = {
                saves.markPendingAdSpin()
                _binding?.let { currentBinding ->
                    currentBinding.btnWatchAdSpin.isEnabled = false
                    currentBinding.btnWatchAdSpin.isVisible = false
                    currentBinding.spinSubtitle.text =
                        getString(R.string.lucky_spin_bonus_pending)
                }
                context?.let { context ->
                    android.widget.Toast.makeText(
                        context, R.string.lucky_spin_bonus_pending, android.widget.Toast.LENGTH_LONG
                    ).show()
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
