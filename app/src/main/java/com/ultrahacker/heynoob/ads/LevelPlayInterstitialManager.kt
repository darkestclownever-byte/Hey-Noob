package com.ultrahacker.heynoob.ads

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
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
        private const val INITIAL_RETRY_DELAY_MS = 30_000L
        private const val MAX_RETRY_DELAY_MS = 5 * 60_000L
    }

    private var completionsSinceLastShow = 0
    @Volatile private var sdkInitialized = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var retryDelayMs = INITIAL_RETRY_DELAY_MS
    private var retryLoad: Runnable? = null

    init {
        IronSource.setLevelPlayInterstitialListener(object : LevelPlayInterstitialListener {
            override fun onAdReady(adInfo: AdInfo?) {
                AppLogger.i("LevelPlay interstitial ad is ready")
                retryDelayMs = INITIAL_RETRY_DELAY_MS
                cancelScheduledRetry()
            }

            override fun onAdLoadFailed(error: IronSourceError?) {
                AppLogger.w("LevelPlay Interstitial ad failed to load: ${error?.errorMessage}")
                scheduleRetry()
            }

            override fun onAdOpened(adInfo: AdInfo?) {}

            override fun onAdClosed(adInfo: AdInfo?) {
                loadAd()
            }

            override fun onAdShowSucceeded(adInfo: AdInfo?) {}

            override fun onAdShowFailed(error: IronSourceError?, adInfo: AdInfo?) {
                AppLogger.w("LevelPlay Interstitial ad failed to show: ${error?.errorMessage}")
                scheduleRetry()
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
        cancelScheduledRetry()
        IronSource.loadInterstitial()
    }

    private fun scheduleRetry() {
        if (!sdkInitialized || retryLoad != null) return
        val delayMs = retryDelayMs
        retryDelayMs = (retryDelayMs * 2).coerceAtMost(MAX_RETRY_DELAY_MS)
        val retry = Runnable {
            retryLoad = null
            loadAd()
        }
        retryLoad = retry
        AppLogger.i("Retrying LevelPlay interstitial load in ${delayMs}ms")
        mainHandler.postDelayed(retry, delayMs)
    }

    private fun cancelScheduledRetry() {
        retryLoad?.let(mainHandler::removeCallbacks)
        retryLoad = null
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
