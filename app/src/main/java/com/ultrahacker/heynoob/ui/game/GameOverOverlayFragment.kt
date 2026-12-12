package com.ultrahacker.heynoob.ui.game

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.ads.LevelPlayRewardedManager
import com.ultrahacker.heynoob.databinding.FragmentGameOverBinding
import com.ultrahacker.heynoob.engine.GameEngine

/**
 * Game-over overlay with option to watch a LevelPlay Rewarded Ad for +1 Extra Life.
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

        binding.btnWatchAdLife.setOnClickListener {
            binding.btnWatchAdLife.isEnabled = false
            app.rewardedAds.showAd(
                activity = requireActivity(),
                placementName = LevelPlayRewardedManager.PLACEMENT_REWARDED_LIFE,
                onReward = {
                    GameEngine.grantExtraLife()
                    context?.let {
                        Toast.makeText(it, "+1 Extra Life Granted!", Toast.LENGTH_SHORT).show()
                    }
                    if (isAdded) dismissAllowingStateLoss()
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
