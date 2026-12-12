package com.ultrahacker.heynoob.ui.menu

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.ads.RewardClaimDialog
import com.ultrahacker.heynoob.databinding.FragmentDailyRewardBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Daily Reward: a 7-day cycling coin streak, claimable once per calendar
 * day. Shown from MainMenuActivity when a reward is available. All the
 * actual eligibility/streak logic lives in SaveSystem -- this fragment is
 * display + the claim button only.
 *
 * When already claimed today, shows a live countdown to the next reward,
 * computed fresh every second from SaveSystem.nextDailyRewardAtMs() (a
 * persistent timestamp) rather than counting down an in-memory number --
 * so it's always correct even if the dialog was reopened, the app was
 * restarted, or real time elapsed while it wasn't showing at all.
 */
class DailyRewardDialogFragment : DialogFragment() {

    private var _binding: FragmentDailyRewardBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        setStyle(STYLE_NO_FRAME, R.style.Theme_HeyNoob)
        _binding = FragmentDailyRewardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        isCancelable = true

        val saves = (requireActivity().application as HeyNoobApp).saves
        val today = saves.currentDailyRewardDay()

        binding.dailyRewardSubtitle.text =
            getString(R.string.daily_reward_subtitle_fmt, today)

        val cells = listOf(
            binding.day1, binding.day2, binding.day3, binding.day4,
            binding.day5, binding.day6, binding.day7
        )
        cells.forEachIndexed { i, cell: TextView ->
            val day = i + 1
            val coins = saves.dailyRewardCoinsFor(day)
            cell.text = "Day $day\n🪙$coins"
            cell.background = requireContext().getDrawable(
                if (day == today) R.drawable.daily_reward_cell_current_bg
                else R.drawable.daily_reward_cell_bg
            )
            cell.alpha = if (day < today) 0.45f else 1.0f
        }

        binding.btnClaim.text = getString(R.string.daily_reward_claim_fmt, saves.dailyRewardCoinsFor(today))
        applyAvailability(saves.canClaimDailyReward())

        binding.btnClaim.setOnClickListener {
            // Disable immediately so a rapid double-tap can't fire this
            // twice before canClaimDailyReward() reflects the first claim
            // (claimDailyReward() itself is also idempotent -- see
            // SaveSystem -- this is just belt-and-suspenders against a
            // visible double-animation/double-toast).
            binding.btnClaim.isEnabled = false
            (requireActivity().application as HeyNoobApp).audio.playSfx("reward_win")
            val granted = saves.claimDailyReward()
            if (granted != null) {
                offerWatchAdDouble(granted)
            } else {
                dismiss()
            }
        }
        binding.btnDailyRewardLater.setOnClickListener { dismiss() }

        startCountdownIfNeeded(saves)
    }

    /** After a successful claim, offers a one-time bonus of a flat
     * [com.ultrahacker.heynoob.ads.RewardedAdManager.AD_REWARD_COINS]
     * coins for watching an ad -- same fixed amount as every other
     * "Watch Ad" entry point (Shop, Lucky Spin), not a multiplier of
     * today's streak reward. Purely additive -- skipping it (via the
     * Later button, still visible) just keeps the normal daily reward,
     * same as before this existed. */
    private fun offerWatchAdDouble(grantedCoins: Int) {
        val app = requireActivity().application as HeyNoobApp
        val bonusCoins = com.ultrahacker.heynoob.ads.RewardedAdManager.AD_REWARD_COINS
        binding.btnClaim.isVisible = false
        binding.btnWatchAdDouble.isVisible = true
        binding.btnWatchAdDouble.text = getString(R.string.watch_ad_double_fmt, bonusCoins)
        binding.btnWatchAdDouble.setOnClickListener {
            binding.btnWatchAdDouble.isEnabled = false
            app.rewardedAds.showAd(
                activity = requireActivity(),
                onReward = {
                    if (isAdded) {
                        val rewardLabel = getString(R.string.reward_claim_coins_fmt, bonusCoins)
                        RewardClaimDialog.show(
                            requireActivity(),
                            getString(R.string.reward_claim_prompt_fmt, rewardLabel)
                        ) {
                            app.saves.addCoins(bonusCoins)
                            app.audio.playSfx("reward_win")
                            if (isAdded) dismissAllowingStateLoss()
                        }
                    }
                },
                onUnavailable = {
                    _binding?.btnWatchAdDouble?.isEnabled = true
                    context?.let { context ->
                        android.widget.Toast.makeText(
                            context, R.string.watch_ad_not_ready, android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onDismissed = { _binding?.btnWatchAdDouble?.isEnabled = true }
            )
        }
    }

    private fun applyAvailability(canClaim: Boolean) {
        binding.btnClaim.isEnabled = canClaim
        binding.btnClaim.isVisible = canClaim
        binding.dailyRewardCountdown.isVisible = !canClaim
    }

    private fun startCountdownIfNeeded(saves: com.ultrahacker.heynoob.save.SaveSystem) {
        val nextAt = saves.nextDailyRewardAtMs() ?: return
        applyAvailability(false)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    val remaining = nextAt - System.currentTimeMillis()
                    if (remaining <= 0) {
                        // Cooldown just expired while the dialog was open --
                        // flip straight to the claimable state instead of
                        // showing 00:00:00 and requiring a re-open.
                        applyAvailability(true)
                        binding.btnClaim.text =
                            getString(R.string.daily_reward_claim_fmt, saves.dailyRewardCoinsFor(saves.currentDailyRewardDay()))
                        break
                    }
                    binding.dailyRewardCountdown.text =
                        getString(R.string.daily_reward_countdown_fmt, formatDuration(remaining))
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
        const val TAG = "daily_reward"
    }
}
