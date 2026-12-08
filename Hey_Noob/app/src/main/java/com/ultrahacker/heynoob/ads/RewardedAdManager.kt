package com.ultrahacker.heynoob.ads

import android.app.Activity

/**
 * LevelPlay Rewarded Ad Manager compatibility wrapper
 */
class RewardedAdManager(private val levelPlayManager: LevelPlayRewardedManager) {

    companion object {
        const val AD_REWARD_COINS = LevelPlayRewardedManager.AD_REWARD_COINS
    }

    fun loadAd() {
        levelPlayManager.loadAd()
    }

    fun isReady(): Boolean = levelPlayManager.isReady()

    fun showAd(
        activity: Activity,
        placementName: String = LevelPlayRewardedManager.PLACEMENT_REWARDED_COINS,
        onReward: (Any?) -> Unit,
        onUnavailable: () -> Unit = {}
    ) {
        levelPlayManager.showAd(
            activity = activity,
            placementName = placementName,
            onReward = { onReward(null) },
            onUnavailable = onUnavailable
        )
    }
}
