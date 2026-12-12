package com.ultrahacker.heynoob.ads

import android.app.Activity
import android.content.Context
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.ultrahacker.heynoob.logging.AppLogger
import com.ultrahacker.heynoob.save.SaveSystem

/** Direct Google Mobile Ads interstitial inventory. Uses Google's official test unit ID. */
class GoogleInterstitialManager(context: Context) {

    companion object {
        const val SHOW_EVERY_N_COMPLETIONS = 3
        private const val TEST_INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-3940256099942544/1033173712"
    }

    private val appContext = context.applicationContext
    private var completionsSinceLastShow = 0
    private var interstitialAd: InterstitialAd? = null
    private var isLoading = false

    fun loadAd() {
        if (isLoading || interstitialAd != null) return
        isLoading = true
        InterstitialAd.load(
            appContext,
            TEST_INTERSTITIAL_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    isLoading = false
                    interstitialAd = ad
                    AppLogger.i("Google AdMob interstitial test ad loaded")
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    isLoading = false
                    interstitialAd = null
                    AppLogger.w("Google AdMob interstitial test ad failed to load: ${error.message} (code=${error.code})")
                }
            }
        )
    }

    fun onSdkInitialized() = loadAd()

    fun maybeShowAfterLevelComplete(activity: Activity, saves: SaveSystem) {
        if (saves.isAdsRemoved()) return

        completionsSinceLastShow++
        if (completionsSinceLastShow < SHOW_EVERY_N_COMPLETIONS) return

        val ad = interstitialAd
        if (ad == null) {
            AppLogger.i("Google AdMob interstitial test ad not ready at level-completion threshold")
            loadAd()
            return
        }

        completionsSinceLastShow = 0
        interstitialAd = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                loadAd()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                AppLogger.w("Google AdMob interstitial test ad failed to show: ${error.message}")
                loadAd()
            }
        }
        AppLogger.i("Showing Google AdMob interstitial test ad after $SHOW_EVERY_N_COMPLETIONS completed levels")
        ad.show(activity)
    }
}
