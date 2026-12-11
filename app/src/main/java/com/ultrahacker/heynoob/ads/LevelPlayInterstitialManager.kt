package com.ultrahacker.heynoob.ads

import android.app.Activity
import android.content.Context
import com.ironsource.mediationsdk.IronSource
import com.ironsource.mediationsdk.adunit.adapter.utility.AdInfo
import com.ironsource.mediationsdk.logger.IronSourceError
import com.ironsource.mediationsdk.sdk.LevelPlayInterstitialListener
import com.ultrahacker.heynoob.logging.AppLogger
import com.ultrahacker.heynoob.save.SaveSystem

class LevelPlayInterstitialManager(private val context: Context) {

    companion object {
        const val SHOW_EVERY_N_COMPLETIONS = 3
        const val INTERSTITIAL_PLACEMENT_NAME = "Interstitial_Main"
    }

    private var completionsSinceLastShow = 0
    @Volatile private var sdkInitialized = false

    init {
        IronSource.setLevelPlayInterstitialListener(object : LevelPlayInterstitialListener {
            override fun onAdReady(adInfo: AdInfo?) {
                AppLogger.i("Unity/LevelPlay interstitial ad is ready")
            }

            override fun onAdLoadFailed(error: IronSourceError?) {
                AppLogger.w("LevelPlay Interstitial ad failed to load: ${error?.errorMessage}")
                loadAd()
            }

            override fun onAdOpened(adInfo: AdInfo?) {}

            override fun onAdClosed(adInfo: AdInfo?) {
                loadAd()
            }

            override fun onAdShowSucceeded(adInfo: AdInfo?) {}

            override fun onAdShowFailed(error: IronSourceError?, adInfo: AdInfo?) {
                AppLogger.w("LevelPlay Interstitial ad failed to show: ${error?.errorMessage}")
                loadAd()
            }

            override fun onAdClicked(adInfo: AdInfo?) {}
        })
    }

    /** Called from LevelPlay's initialization-success callback. */
    fun onSdkInitialized() {
        sdkInitialized = true
        loadAd()
    }

    fun loadAd() {
        if (!sdkInitialized) {
            AppLogger.i("Interstitial ad load deferred until LevelPlay initialization completes")
            return
        }
        IronSource.loadInterstitial()
    }

    fun maybeShowAfterLevelComplete(activity: Activity, saves: SaveSystem) {
        if (saves.isAdsRemoved()) return

        completionsSinceLastShow++
        if (completionsSinceLastShow < SHOW_EVERY_N_COMPLETIONS) return

        if (IronSource.isInterstitialReady()) {
            completionsSinceLastShow = 0
            AppLogger.i("Showing LevelPlay interstitial after $SHOW_EVERY_N_COMPLETIONS completed levels")
            IronSource.showInterstitial(INTERSTITIAL_PLACEMENT_NAME)
        } else {
            AppLogger.w("Interstitial not ready at level-completion threshold; requesting another load")
            loadAd()
        }
    }
}
