package com.ultrahacker.heynoob.ads

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.logging.AppLogger
import java.lang.ref.WeakReference

/** Direct Google Mobile Ads rewarded inventory. Uses Google's official test unit ID. */
class GoogleRewardedManager(context: Context) {

    companion object {
        const val AD_REWARD_COINS = 25
        const val PLACEMENT_REWARDED_COINS = "Rewarded_Coins"
        const val PLACEMENT_REWARDED_LIFE = "Rewarded_Life"
        private const val TEST_REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"
        private const val AD_READY_TIMEOUT_MS = 20_000L
    }

    private data class ShowRequest(
        val activity: WeakReference<Activity>,
        val onReward: () -> Unit,
        val onUnavailable: () -> Unit,
        val onDismissed: () -> Unit
    )

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var rewardedAd: RewardedAd? = null
    private var isLoading = false
    private var waitingRequest: ShowRequest? = null
    private var readyTimeout: Runnable? = null
    private var activeRequest: ShowRequest? = null
    private var earnedForActiveShow = false

    fun loadAd() {
        if (isLoading || rewardedAd != null) return
        isLoading = true
        RewardedAd.load(
            appContext,
            TEST_REWARDED_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    isLoading = false
                    rewardedAd = ad
                    AppLogger.i("Google AdMob rewarded test ad loaded")
                    mainHandler.post { showWaitingRequestIfReady() }
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    isLoading = false
                    rewardedAd = null
                    AppLogger.w("Google AdMob rewarded test ad failed to load: ${error.message} (code=${error.code})")
                    mainHandler.post { failWaitingRequest() }
                }
            }
        )
    }

    fun isReady(): Boolean = rewardedAd != null

    fun showAd(
        activity: Activity,
        placementName: String = PLACEMENT_REWARDED_COINS,
        onReward: () -> Unit,
        onUnavailable: () -> Unit = {},
        onDismissed: () -> Unit = {}
    ) {
        // Keep the existing call signature so the app's reward entry points
        // remain unchanged. Google test ads do not have LevelPlay placements.
        @Suppress("UNUSED_VARIABLE")
        val ignoredPlacementName = placementName
        mainHandler.post {
            if (waitingRequest != null || activeRequest != null) {
                AppLogger.w("Google AdMob rewarded request ignored: another ad is pending")
                onUnavailable()
                return@post
            }
            val request = ShowRequest(WeakReference(activity), onReward, onUnavailable, onDismissed)
            if (rewardedAd != null) {
                showLoadedAd(request)
            } else {
                waitingRequest = request
                Toast.makeText(activity, R.string.watch_ad_loading, Toast.LENGTH_SHORT).show()
                val timeout = Runnable { failWaitingRequest() }
                readyTimeout = timeout
                mainHandler.postDelayed(timeout, AD_READY_TIMEOUT_MS)
                loadAd()
            }
        }
    }

    private fun showWaitingRequestIfReady() {
        val request = waitingRequest ?: return
        if (rewardedAd == null) return
        clearWaitingRequest()
        showLoadedAd(request)
    }

    private fun showLoadedAd(request: ShowRequest) {
        val activity = request.activity.get()
        val ad = rewardedAd
        if (activity == null || activity.isFinishing || activity.isDestroyed || ad == null) {
            request.onUnavailable()
            return
        }

        rewardedAd = null // a RewardedAd instance can be shown only once
        activeRequest = request
        earnedForActiveShow = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                AppLogger.i("Showing Google AdMob rewarded test ad")
            }

            override fun onAdDismissedFullScreenContent() {
                finishActiveShow()
                loadAd()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                AppLogger.w("Google AdMob rewarded test ad failed to show: ${error.message}")
                val failed = activeRequest
                clearActiveShow()
                failed?.onUnavailable?.invoke()
                loadAd()
            }
        }
        ad.show(activity) {
            earnedForActiveShow = true
            activeRequest?.onReward?.invoke()
        }
    }

    private fun finishActiveShow() {
        val request = activeRequest
        val earned = earnedForActiveShow
        clearActiveShow()
        if (!earned) request?.onDismissed?.invoke()
    }

    private fun clearActiveShow() {
        activeRequest = null
        earnedForActiveShow = false
    }

    private fun failWaitingRequest() {
        val request = waitingRequest ?: return
        clearWaitingRequest()
        request.onUnavailable()
    }

    private fun clearWaitingRequest() {
        readyTimeout?.let(mainHandler::removeCallbacks)
        readyTimeout = null
        waitingRequest = null
    }
}
