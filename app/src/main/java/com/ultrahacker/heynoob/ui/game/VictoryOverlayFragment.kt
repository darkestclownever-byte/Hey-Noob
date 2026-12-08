package com.ultrahacker.heynoob.ui.game

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.ultrahacker.heynoob.GameActivity
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.databinding.FragmentVictoryBinding
import com.ultrahacker.heynoob.engine.GameEngine
import kotlinx.coroutines.launch

/**
 * Victory overlay shown after a level is cleared. Persists progress to the
 * save system and lets the player advance, replay, or return to the menu.
 */
class VictoryOverlayFragment : DialogFragment() {

    private var _binding: FragmentVictoryBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        setStyle(STYLE_NO_FRAME, R.style.Theme_HeyNoob)
        _binding = FragmentVictoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        isCancelable = false

        val levelId = GameEngine.currentLevelId
        val deaths = GameEngine.totalDeaths
        val timeMs = GameEngine.elapsedTimeMs
        val coins = GameEngine.levelCoins

        val app = requireActivity().application as HeyNoobApp
        val saves = app.saves
        saves.markLevelCompleted(levelId, deaths, timeMs)
        app.analytics.track(
            com.ultrahacker.heynoob.analytics.events.AnalyticsEvent.LevelCompleted(levelId, timeMs, deaths)
        )

        // Achievements tied to *how* this level was cleared. All three were
        // defined in AchievementCatalog/hn_achievements.c but never actually
        // checked anywhere -- this is the first time any of them can unlock.
        if (deaths == 0) saves.unlockAchievement("survivor")
        if (!GameEngine.checkpointTouched) saves.unlockAchievement("no_checkpoint")
        // World boundaries: LEVELS_PER_WORLD = 50, so level id 49 is the last
        // level of World 1 and 249 is the last level of World 5.
        if (levelId == 49) saves.unlockAchievement("world_one")
        if (levelId == 249) saves.unlockAchievement("world_five")

        // Same idea for the two that needed a small native addition: par
        // time wasn't exposed to Kotlin at all before, and "total coins in
        // this level" (as opposed to how many were collected) didn't exist
        // anywhere -- both added alongside this fix.
        // "Quick Feet" is specifically level 50 (id 49) under par, per
        // AchievementCatalog's description -- not any level.
        val parTimeMs = GameEngine.levelParTimeMs()
        if (levelId == 49 && parTimeMs > 0 && timeMs < parTimeMs.toLong()) {
            saves.unlockAchievement("speed_50")
        }
        val totalCoins = GameEngine.levelTotalCoins()
        if (totalCoins > 0 && coins >= totalCoins) saves.unlockAchievement("all_coins")

        // Leaderboards: global updates on every completion (cheap, one
        // small doc); per-level Fastest/Lowest-Deaths only submit when this
        // attempt actually beat the locally-stored personal best, so a
        // level replayed 20 times doesn't write 20 leaderboard entries.
        val best = saves.recordLevelBest(levelId, timeMs, deaths)
        saves.onLevelCleared(levelId, deaths, GameEngine.checkpointTouched)
        // Automatic ad, not player-initiated -- see InterstitialAdManager
        // for the Remove Ads gate and frequency cap. Fires here (as the
        // victory screen appears) rather than on a button tap, so it never
        // gets confused with the player's own choice to watch a Rewarded ad.
        app.interstitialAds.maybeShowAfterLevelComplete(requireActivity(), saves)
        lifecycleScope.launch {
            app.leaderboard.submitGlobal(saves.progress.value.furthestLevel, saves.progress.value.coins)
            if (best.newTimeBest || best.newDeathsBest) {
                app.leaderboard.submitLevelScore(levelId, timeMs, deaths)
            }
        }

        binding.victoryStats.text = "Time ${formatTime(timeMs)} · Deaths $deaths · Coins $coins"

        binding.btnNext.setOnClickListener { loadLevel(levelId + 1) }
        binding.btnReplay.setOnClickListener { loadLevel(levelId) }
        binding.btnVictoryMenu.setOnClickListener {
            GameEngine.unloadLevel()
            requireActivity().finish()
        }
    }

    private fun loadLevel(id: Int) {
        (requireActivity() as? GameActivity)?.let {
            dismiss()
            it.recreateWithLevel(id)
        }
    }

    private fun formatTime(ms: Long): String {
        val s = ms / 1000
        return "%02d:%02d".format(s / 60, s % 60)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "victory_overlay"
    }
}