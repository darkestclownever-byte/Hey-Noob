package com.ultrahacker.heynoob.ui.challenges

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.databinding.ActivityChallengesBinding

/**
 * Shows today's daily challenge and this week's weekly challenge, both
 * generated deterministically from the date (see ChallengeCatalog) -- there
 * is no server call here, refresh() just re-derives "what is today's
 * challenge" and reads local (Cloud-synced) progress against it.
 */
class ChallengesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityChallengesBinding
    private lateinit var app: HeyNoobApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityChallengesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        app = application as HeyNoobApp

        binding.toolbar.setNavigationOnClickListener { finish() }
        refresh()
    }

    private fun refresh() {
        val saves = app.saves

        val dailyDef = saves.currentDailyChallenge()
        val dailyState = saves.dailyChallengeState()
        binding.dailyDesc.text = dailyDef.description
        binding.dailyProgress.max = dailyDef.target
        binding.dailyProgress.progress = dailyState.progress.coerceAtMost(dailyDef.target)
        binding.dailyProgressText.text =
            getString(R.string.challenge_progress_fmt, dailyState.progress.coerceAtMost(dailyDef.target), dailyDef.target)
        binding.btnClaimDaily.isEnabled = !dailyState.claimed && dailyState.progress >= dailyDef.target
        binding.btnClaimDaily.text = when {
            dailyState.claimed -> getString(R.string.challenge_claimed)
            dailyState.progress >= dailyDef.target -> getString(R.string.challenge_claim_fmt, dailyDef.rewardCoins)
            else -> getString(R.string.challenge_in_progress)
        }
        binding.btnClaimDaily.setOnClickListener {
            saves.claimDailyChallenge()
            refresh()
        }

        val weeklyDef = saves.currentWeeklyChallenge()
        val weeklyState = saves.weeklyChallengeState()
        binding.weeklyDesc.text = weeklyDef.description
        binding.weeklyProgress.max = weeklyDef.target
        binding.weeklyProgress.progress = weeklyState.progress.coerceAtMost(weeklyDef.target)
        binding.weeklyProgressText.text =
            getString(R.string.challenge_progress_fmt, weeklyState.progress.coerceAtMost(weeklyDef.target), weeklyDef.target)
        binding.btnClaimWeekly.isEnabled = !weeklyState.claimed && weeklyState.progress >= weeklyDef.target
        binding.btnClaimWeekly.text = when {
            weeklyState.claimed -> getString(R.string.challenge_claimed)
            weeklyState.progress >= weeklyDef.target -> getString(R.string.challenge_claim_fmt, weeklyDef.rewardCoins)
            else -> getString(R.string.challenge_in_progress)
        }
        binding.btnClaimWeekly.setOnClickListener {
            saves.claimWeeklyChallenge()
            refresh()
        }
    }
}
