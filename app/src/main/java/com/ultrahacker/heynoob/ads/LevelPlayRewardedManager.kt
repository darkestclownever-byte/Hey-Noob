package com.ultrahacker.heynoob.ads

import android.app.Activity
import android.content.Context
import com.ironsource.mediationsdk.IronSource
import com.ironsource.mediationsdk.adunit.adapter.utility.AdInfo
import com.ironsource.mediationsdk.logger.IronSourceError
import com.ironsource.mediationsdk.model.Placement
import com.ironsource.mediationsdk.sdk.LevelPlayRewardedVideoListener
import com.ultrahacker.heynoob.logging.AppLogger

class LevelPlayRewardedManager(private val context: Context) {

    companion object {
        const val AD_REWARD_COINS = 25
        const val PLACEMENT_REWARDED_COINS = "Rewarded_Coins"
        const val PLACEMENT_REWARDED_LIFE = "Rewarded_Life"
    }

    private var isEarned = false
    private var pendingRewardCallback: (() -> Unit)? = null

    init {
        IronSource.setLevelPlayRewardedVideoListener(object : LevelPlayRewardedVideoListener {
            override fun onAdAvailable(adInfo: AdInfo?) {}
            override fun onAdUnavailable() {}
            override fun onAdOpened(adInfo: AdInfo?) {}
            override fun onAdClosed(adInfo: AdInfo?) {
                if (isEarned) {
                    pendingRewardCallback?.invoke()
                }
                isEarned = false
                pendingRewardCallback = null
                loadAd()
            }

            override fun onAdRewarded(placement: Placement?, adInfo: AdInfo?) {
                isEarned = true
            }

            override fun onAdShowFailed(error: IronSourceError?, adInfo: AdInfo?) {
                isEarned = false
                pendingRewardCallback = null
                AppLogger.w("LevelPlay Rewarded ad failed to show: ${error?.errorMessage}")
            }

            override fun onAdClicked(placement: Placement?, adInfo: AdInfo?) {}
        })
    }

    fun loadAd() {
        IronSource.loadRewardedVideo()
    }

    fun isReady(): Boolean = IronSource.isRewardedVideoAvailable()

    fun showAd(
        activity: Activity,
        placementName: String = PLACEMENT_REWARDED_COINS,
        onReward: () -> Unit,
        onUnavailable: () -> Unit = {}
    ) {
        if (isReady()) {
            pendingRewardCallback = onReward
            IronSource.showRewardedVideo(placementName)
        } else {
            onUnavailable()
            loadAd()
        }
    }
}
