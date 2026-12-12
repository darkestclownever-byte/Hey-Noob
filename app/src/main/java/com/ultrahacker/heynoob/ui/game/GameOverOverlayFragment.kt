package com.ultrahacker.heynoob.ui.game

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.ads.GoogleRewardedManager
import com.ultrahacker.heynoob.ads.RewardClaimDialog
import com.ultrahacker.heynoob.databinding.FragmentGameOverBinding
import com.ultrahacker.heynoob.engine.GameEngine

/**
 * Game-over overlay with option to watch a Google test rewarded ad for +1 Extra Life.
 */
class GameOverOverlayFragment : DialogFragment() {

    private var _binding: FragmentGameOverBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        setStyle(STYLE_NO_FRAME, R.style.Theme_HeyNoob)
        _binding = FragmentGameOverBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        isCancelable = false

        val app = requireActivity().application as HeyNoobApp

        binding.deathCount.text = "Out of attempts! (${GameEngine.totalDeaths}/3 deaths)"
        // A fresh run has three built-in attempts and may claim at most two
        // ad-funded extra lives. The native engine also enforces this cap.
        binding.btnWatchAdLife.visibility =
            if (GameEngine.extraLivesRemaining() > 0) View.VISIBLE else View.GONE

        binding.btnWatchAdLife.setOnClickListener {
            binding.btnWatchAdLife.isEnabled = false
            app.rewardedAds.showAd(
                activity = requireActivity(),
                placementName = GoogleRewardedManager.PLACEMENT_REWARDED_LIFE,
                onReward = {
                    if (isAdded) {
                        RewardClaimDialog.show(
                            requireActivity(),
                            getString(R.string.reward_claim_prompt_fmt, getString(R.string.reward_claim_extra_life))
                        ) {
                            GameEngine.grantExtraLife()
                            if (isAdded) dismissAllowingStateLoss()
                        }
                    }
                },
                onUnavailable = {
                    _binding?.btnWatchAdLife?.isEnabled = true
                    context?.let {
                        Toast.makeText(it, R.string.watch_ad_not_ready, Toast.LENGTH_SHORT).show()
                    }
                },
                onDismissed = { _binding?.btnWatchAdLife?.isEnabled = true }
            )
        }

        binding.btnRetry.setOnClickListener {
            // Restart resets the death counter -> a fresh set of 3 attempts.
            GameEngine.restart()
            dismiss()
        }

        binding.btnGameOverMenu.setOnClickListener {
            GameEngine.unloadLevel()
            requireActivity().finish()  // returns to Level Selection / Main Menu
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "game_over_overlay"
    }
}
