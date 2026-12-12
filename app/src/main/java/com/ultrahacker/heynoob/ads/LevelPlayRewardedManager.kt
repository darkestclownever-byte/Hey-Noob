package com.ultrahacker.heynoob.ads

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.ironsource.mediationsdk.IronSource
import com.ironsource.mediationsdk.adunit.adapter.utility.AdInfo
import com.ironsource.mediationsdk.logger.IronSourceError
import com.ironsource.mediationsdk.model.Placement
import com.ironsource.mediationsdk.sdk.LevelPlayRewardedVideoManualListener
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.logging.AppLogger
import java.lang.ref.WeakReference

class LevelPlayRewardedManager(context: Context) {

    companion object {
        const val AD_REWARD_COINS = 25
        const val PLACEMENT_REWARDED_COINS = "Rewarded_Coins"
        const val PLACEMENT_REWARDED_LIFE = "Rewarded_Life"
        private const val AD_READY_TIMEOUT_MS = 20_000L
    }

    private data class ShowRequest(
        val activity: WeakReference<Activity>,
        val placementName: String,
        val onReward: () -> Unit,
        val onUnavailable: () -> Unit,
        val onDismissed: () -> Unit
    )

    @Suppress("unused")
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var sdkInitialized = false
    private var waitingRequest: ShowRequest? = null
    private var unavailableForActiveShow: (() -> Unit)? = null
    private var dismissedForActiveShow: (() -> Unit)? = null
    private var pendingRewardCallback: (() -> Unit)? = null
    private var readyTimeout: Runnable? = null
    private var isEarned = false

    init {
        // This manual listener both selects manual-load mode and receives
        // the manual loader's onAdReady/onAdLoadFailed callbacks. It must be
        // registered before IronSource.init() is called in HeyNoobApp.
        IronSource.setLevelPlayRewardedVideoManualListener(object : LevelPlayRewardedVideoManualListener {
            override fun onAdReady(adInfo: AdInfo?) {
                AppLogger.i("LevelPlay rewarded ad is ready")
                mainHandler.post { showWaitingRequestIfPossible() }
            }

            override fun onAdLoadFailed(error: IronSourceError?) {
                AppLogger.w("LevelPlay rewarded ad failed to load: ${error?.errorMessage}")
                mainHandler.post { failWaitingRequest() }
            }

            override fun onAdOpened(adInfo: AdInfo?) {
                AppLogger.i("LevelPlay rewarded ad opened")
            }

            override fun onAdClosed(adInfo: AdInfo?) {
                val earned = isEarned
                val reward = pendingRewardCallback
                val dismissed = dismissedForActiveShow
                clearActiveShow()
                if (earned) reward?.invoke() else dismissed?.invoke()
                loadAd()
            }

            override fun onAdRewarded(placement: Placement?, adInfo: AdInfo?) {
                isEarned = true
            }

            override fun onAdShowFailed(error: IronSourceError?, adInfo: AdInfo?) {
                AppLogger.w("LevelPlay Rewarded ad failed to show: ${error?.errorMessage}")
                val unavailable = unavailableForActiveShow
                clearActiveShow()
                unavailable?.invoke()
            }

            override fun onAdClicked(placement: Placement?, adInfo: AdInfo?) {}
        })
    }

    /** Called from LevelPlay's initialization-success callback. */
    fun onSdkInitialized() {
        sdkInitialized = true
        loadAd()
    }

    fun loadAd() {
        if (!sdkInitialized) {
            AppLogger.i("Rewarded ad load deferred until LevelPlay initialization completes")
            return
        }
        IronSource.loadRewardedVideo()
    }

    fun isReady(): Boolean = IronSource.isRewardedVideoAvailable()

    /**
     * If inventory is still loading, keep the player's request alive and show
     * the ad automatically when LevelPlay reports it ready. Only report
     * unavailable after a no-fill callback or a bounded timeout.
     */
    fun showAd(
        activity: Activity,
        placementName: String = PLACEMENT_REWARDED_COINS,
        onReward: () -> Unit,
        onUnavailable: () -> Unit = {},
        onDismissed: () -> Unit = {}
    ) {
        mainHandler.post {
            if (waitingRequest != null || pendingRewardCallback != null) {
                AppLogger.w("Rewarded ad request ignored: another rewarded ad is already pending")
                onUnavailable()
                return@post
            }

            val request = ShowRequest(
                activity = WeakReference(activity),
                placementName = placementName,
                onReward = onReward,
                onUnavailable = onUnavailable,
                onDismissed = onDismissed
            )
            if (isReady()) {
                startShowing(request)
            } else {
                AppLogger.i("Rewarded ad requested before inventory was ready; waiting up to ${AD_READY_TIMEOUT_MS}ms")
                Toast.makeText(activity, R.string.watch_ad_loading, Toast.LENGTH_SHORT).show()
                waitingRequest = request
                val timeout = Runnable { failWaitingRequest() }
                readyTimeout = timeout
                mainHandler.postDelayed(timeout, AD_READY_TIMEOUT_MS)
                loadAd()
            }
        }
    }

    private fun showWaitingRequestIfPossible() {
        val request = waitingRequest ?: return
        if (!isReady()) return
        clearWaitingRequest()
        startShowing(request)
    }

    private fun startShowing(request: ShowRequest) {
        val activity = request.activity.get()
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            request.onUnavailable()
            return
        }
        isEarned = false
        pendingRewardCallback = request.onReward
        unavailableForActiveShow = request.onUnavailable
        dismissedForActiveShow = request.onDismissed
        AppLogger.i("Showing LevelPlay rewarded ad for placement ${request.placementName}")
        IronSource.showRewardedVideo(request.placementName)
    }

    private fun failWaitingRequest() {
        val request = waitingRequest ?: return
        clearWaitingRequest()
        request.onUnavailable()
    }

    private fun clearWaitingRequest() {
        readyTimeout?.let { mainHandler.removeCallbacks(it) }
        readyTimeout = null
        waitingRequest = null
    }

    private fun clearActiveShow() {
        isEarned = false
        pendingRewardCallback = null
        unavailableForActiveShow = null
        dismissedForActiveShow = null
    }
}
