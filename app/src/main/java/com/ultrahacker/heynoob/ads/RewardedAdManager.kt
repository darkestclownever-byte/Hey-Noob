package com.ultrahacker.heynoob.ads

import android.app.Activity

/** Compatibility wrapper around the direct Google Mobile Ads rewarded manager. */
class RewardedAdManager(private val googleManager: GoogleRewardedManager) {

    companion object {
        const val AD_REWARD_COINS = GoogleRewardedManager.AD_REWARD_COINS
    }

    fun loadAd() {
        googleManager.loadAd()
    }

    fun isReady(): Boolean = googleManager.isReady()

    fun showAd(
        activity: Activity,
        placementName: String = GoogleRewardedManager.PLACEMENT_REWARDED_COINS,
        onReward: (Any?) -> Unit,
        onUnavailable: () -> Unit = {}
    ) {
        googleManager.showAd(
            activity = activity,
            placementName = placementName,
            onReward = { onReward(null) },
            onUnavailable = onUnavailable
        )
    }
}
